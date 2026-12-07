package com.pythoncomputer.blockentity;

import com.pythoncomputer.block.ComputerBlock;
import com.pythoncomputer.fs.DiskData;
import com.pythoncomputer.fs.VirtualFileSystem;
import com.pythoncomputer.item.MemoryDiskItem;
import com.pythoncomputer.lang.PyError;
import com.pythoncomputer.lang.PyHost;
import com.pythoncomputer.lang.PyStdLib;
import com.pythoncomputer.lang.PyValue;
import com.pythoncomputer.lang.PyValue.*;
import com.pythoncomputer.lang.PyVm;
import com.pythoncomputer.menu.ComputerConfigMenu;
import com.pythoncomputer.network.ModNetworking;
import com.pythoncomputer.registry.ModBlockEntities;
import com.pythoncomputer.wireless.WirelessRelaySavedData;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

/**
 * All-in-one Python Computer: holds 1 Memory Disk slot, built-in Wireless Internet module,
 * FE energy storage, Python VM, and Redstone/Monitor integration.
 */
public class ComputerBlockEntity extends BlockEntity implements PyHost {
    public record WirelessEntry(String name, int relayId, boolean online) {}

    public static final int ENERGY_CAPACITY = 20_000;
    public static final int ENERGY_MAX_RECEIVE = 2_000;
    public static final int IDLE_COST = 5;
    public static final int RUN_COST = 20;
    public static final int INSTRUCTIONS_PER_TICK = 2_000;
    public static final int MAX_CONSOLE_LINES = 200;

    private final ModEnergyStorage energy = new ModEnergyStorage(ENERGY_CAPACITY, ENERGY_MAX_RECEIVE, 0, this::setChanged);
    private final List<String> consoleLines = new ArrayList<>();
    private final int[] redstoneOutputs = new int[6];
    private final Set<UUID> openViewers = new HashSet<>();

    private ItemStack disk = ItemStack.EMPTY;
    private final Map<String, Integer> wirelessConnections = new LinkedHashMap<>();

    private String activeFile = "";
    private PyVm vm = null;
    private ComputerBlock.Status status = ComputerBlock.Status.OFF;
    private int errorLine = -1;

    private boolean consoleDirty = false;
    private boolean filesDirty = false;
    private boolean lastHasDisk = false;
    private String lastDiskLabel = "";
    private int syncTicker = 0;

    private final Container diskContainer = new Container() {
        @Override public int getContainerSize() { return 1; }
        @Override public boolean isEmpty() { return disk.isEmpty(); }
        @Override public ItemStack getItem(int slot) { return slot == 0 ? disk : ItemStack.EMPTY; }
        @Override public ItemStack removeItem(int slot, int amount) {
            if (slot != 0 || disk.isEmpty()) return ItemStack.EMPTY;
            ItemStack split = disk.split(amount);
            if (!split.isEmpty()) {
                filesDirty = true;
                setChanged();
            }
            return split;
        }
        @Override public ItemStack removeItemNoUpdate(int slot) {
            if (slot != 0) return ItemStack.EMPTY;
            ItemStack old = disk;
            disk = ItemStack.EMPTY;
            return old;
        }
        @Override public void setItem(int slot, ItemStack stack) {
            if (slot != 0) return;
            disk = stack == null ? ItemStack.EMPTY : stack;
            filesDirty = true;
            setChanged();
        }
        @Override public int getMaxStackSize() { return 1; }
        @Override public void setChanged() { ComputerBlockEntity.this.setChanged(); }
        @Override public boolean stillValid(Player player) {
            return level != null && level.getBlockEntity(worldPosition) == ComputerBlockEntity.this
                    && player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64.0;
        }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot == 0 && stack.getItem() instanceof MemoryDiskItem;
        }
        @Override public void clearContent() {
            disk = ItemStack.EMPTY;
            filesDirty = true;
            setChanged();
        }
    };

    public ComputerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMPUTER_BE.get(), pos, state);
    }

    public Container getDiskContainer() { return diskContainer; }
    public IEnergyStorage getEnergyStorage() { return energy; }
    public int getEnergyStored() { return energy.getEnergyStored(); }
    public int getMaxEnergyStored() { return energy.getMaxEnergyStored(); }
    public ComputerBlock.Status getStatus() { return status; }
    public int getErrorLine() { return errorLine; }
    public String getActiveFile() { return activeFile; }
    public List<String> getConsoleLines() { return new ArrayList<>(consoleLines); }
    public int getRedstoneOutput(Direction worldSide) { return redstoneOutputs[worldSide.get3DDataValue()]; }

    // ==================== INTERNAL DISK ====================

    public boolean hasDisk() {
        return !disk.isEmpty() && disk.getItem() instanceof MemoryDiskItem;
    }

    public ItemStack getDisk() {
        return disk;
    }

    public ItemStack removeDisk() {
        ItemStack old = this.disk;
        this.disk = ItemStack.EMPTY;
        filesDirty = true;
        setChanged();
        return old;
    }

    public String getDiskLabel() {
        if (!hasDisk()) return "";
        return MemoryDiskItem.getDiskData(disk).label();
    }

    public void setDiskLabel(String label) {
        if (!hasDisk()) return;
        DiskData current = MemoryDiskItem.getDiskData(disk);
        MemoryDiskItem.setDiskData(disk, new DiskData(
                label == null || label.isBlank() ? "Disco Sem Nome" : label,
                current.files(),
                current.dirs()
        ));
        filesDirty = true;
        setChanged();
    }

    public VirtualFileSystem getDiskVfsSnapshot() {
        if (!hasDisk()) return new VirtualFileSystem();
        return MemoryDiskItem.getDiskData(disk).toVfs();
    }

    private void saveDiskVfs(VirtualFileSystem vfs) {
        if (!hasDisk()) return;
        String label = getDiskLabel();
        MemoryDiskItem.setDiskData(disk, DiskData.fromVfs(label, vfs));
        setChanged();
    }

    // ==================== BUILT-IN WIRELESS MODULE ====================

    public Map<String, Integer> getWirelessConnections() {
        return new LinkedHashMap<>(wirelessConnections);
    }

    public int getWirelessCount() {
        return wirelessConnections.size();
    }

    @Nullable
    public Integer getRelayIdFor(String name) {
        return wirelessConnections.get(name);
    }

    public void addWirelessConnection(String name, int relayId) {
        if (name == null) return;
        String clean = name.trim();
        if (clean.isEmpty() || relayId <= 0) return;
        wirelessConnections.put(clean, relayId);
        setChanged();
    }

    public void removeWirelessConnection(String name) {
        if (wirelessConnections.remove(name) != null) {
            setChanged();
        }
    }

    @Nullable
    public WirelessRedstoneRelayBlockEntity resolveRedstoneRelay(int relayId) {
        if (!(level instanceof ServerLevel sl) || relayId <= 0) return null;
        GlobalPos gp = WirelessRelaySavedData.get(sl.getServer()).getRelayPos(relayId);
        if (gp == null) return null;
        ServerLevel targetLevel = sl.getServer().getLevel(gp.dimension());
        if (targetLevel == null || !targetLevel.isLoaded(gp.pos())) return null;
        if (targetLevel.getBlockEntity(gp.pos()) instanceof WirelessRedstoneRelayBlockEntity relay
                && relay.getRelayId() == relayId) {
            return relay;
        }
        return null;
    }

    @Nullable
    public WirelessInventoryRelayBlockEntity resolveInventoryRelay(int relayId) {
        if (!(level instanceof ServerLevel sl) || relayId <= 0) return null;
        GlobalPos gp = WirelessRelaySavedData.get(sl.getServer()).getRelayPos(relayId);
        if (gp == null) return null;
        ServerLevel targetLevel = sl.getServer().getLevel(gp.dimension());
        if (targetLevel == null || !targetLevel.isLoaded(gp.pos())) return null;
        if (targetLevel.getBlockEntity(gp.pos()) instanceof WirelessInventoryRelayBlockEntity relay
                && relay.getRelayId() == relayId) {
            return relay;
        }
        return null;
    }

    @Nullable
    public WirelessEntityRelayBlockEntity resolveEntityRelay(int relayId) {
        if (!(level instanceof ServerLevel sl) || relayId <= 0) return null;
        GlobalPos gp = WirelessRelaySavedData.get(sl.getServer()).getRelayPos(relayId);
        if (gp == null) return null;
        ServerLevel targetLevel = sl.getServer().getLevel(gp.dimension());
        if (targetLevel == null || !targetLevel.isLoaded(gp.pos())) return null;
        if (targetLevel.getBlockEntity(gp.pos()) instanceof WirelessEntityRelayBlockEntity relay
                && relay.getRelayId() == relayId) {
            return relay;
        }
        return null;
    }

    public List<WirelessEntry> buildWirelessStatusList() {
        List<WirelessEntry> out = new ArrayList<>(wirelessConnections.size());
        for (Map.Entry<String, Integer> e : wirelessConnections.entrySet()) {
            int id = e.getValue();
            boolean online = resolveRedstoneRelay(id) != null
                    || resolveInventoryRelay(id) != null
                    || resolveEntityRelay(id) != null;
            out.add(new WirelessEntry(e.getKey(), id, online));
        }
        return out;
    }

    @Nullable
    public MonitorBlockEntity findAdjacentMonitor() {
        if (level == null) return null;
        for (Direction dir : Direction.values()) {
            if (level.getBlockEntity(worldPosition.relative(dir)) instanceof MonitorBlockEntity mon) {
                return mon;
            }
        }
        return null;
    }

    public boolean hasMonitor() {
        return findAdjacentMonitor() != null;
    }

    // ==================== TICK LOOP ====================

    public static void serverTick(Level level, BlockPos pos, BlockState state, ComputerBlockEntity be) {
        boolean powered = be.energy.getEnergyStored() >= IDLE_COST;
        boolean diskNow = be.hasDisk();

        if (powered) {
            MonitorBlockEntity mon = be.findAdjacentMonitor();
            if (mon != null) {
                mon.pulseComputerPower();
            }
        }

        if (!diskNow && be.vm != null && be.vm.getState() == PyVm.State.RUNNING) {
            be.vm.stop();
            be.appendConsole("[ERRO] Disco removido! Execucao interrompida.");
            be.clearAllRedstone();
        }

        if (be.vm != null && be.vm.getState() == PyVm.State.RUNNING) {
            if (be.energy.getEnergyStored() < RUN_COST) {
                be.vm.stop();
                be.appendConsole("[ENERGIA] Energia FE esgotada! Conecte um Gerador de Energia.");
                be.clearAllRedstone();
                be.status = ComputerBlock.Status.OFF;
            } else {
                be.energy.consumeInternal(RUN_COST);
                PyVm.State vmState = be.vm.tick(INSTRUCTIONS_PER_TICK);
                if (vmState == PyVm.State.FINISHED) {
                    be.appendConsole("[INFO] Programa finalizado.");
                    be.status = ComputerBlock.Status.IDLE;
                    be.errorLine = -1;
                } else if (vmState == PyVm.State.ERROR) {
                    be.status = ComputerBlock.Status.ERROR;
                    be.errorLine = be.vm.getLastErrorLine();
                } else {
                    be.status = ComputerBlock.Status.RUNNING;
                }
            }
        } else {
            if (powered) {
                be.energy.consumeInternal(IDLE_COST);
                if (be.status == ComputerBlock.Status.OFF) {
                    be.status = ComputerBlock.Status.IDLE;
                }
            } else {
                be.status = ComputerBlock.Status.OFF;
                be.clearAllRedstone();
            }
        }

        if (state.getValue(ComputerBlock.STATUS) != be.status) {
            level.setBlock(pos, state.setValue(ComputerBlock.STATUS, be.status), Block.UPDATE_ALL);
        }

        String nowLabel = be.getDiskLabel();
        if (diskNow != be.lastHasDisk || !nowLabel.equals(be.lastDiskLabel)) {
            be.lastHasDisk = diskNow;
            be.lastDiskLabel = nowLabel;
            be.filesDirty = true;
        }

        be.syncTicker++;
        if (!be.openViewers.isEmpty() && (be.consoleDirty || be.filesDirty || be.syncTicker >= 5)) {
            be.syncTicker = 0;
            boolean sendFiles = be.filesDirty;
            be.consoleDirty = false;
            be.filesDirty = false;
            be.broadcastSync(sendFiles);
        }
    }

    // ==================== SCREENS & ACTIONS ====================

    public void openIdeFor(ServerPlayer player) {
        openViewers.add(player.getUUID());
        ModNetworking.sendOpenIde(player, this);
    }

    public void closeIdeFor(ServerPlayer player) {
        openViewers.remove(player.getUUID());
    }

    public void openConfigFor(ServerPlayer player) {
        player.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.literal("Configuracao do Computador");
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory playerInv, Player p) {
                return new ComputerConfigMenu(id, playerInv, ComputerBlockEntity.this);
            }
        }, buf -> buf.writeBlockPos(worldPosition));
    }

    private void broadcastSync(boolean includeFiles) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        Iterator<UUID> it = openViewers.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(id);
            if (player == null || player.level() != level || player.distanceToSqr(
                    worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) > 100.0) {
                it.remove();
                continue;
            }
            ModNetworking.sendComputerSync(player, this, includeFiles);
        }
    }

    private boolean mutateDisk(java.util.function.Predicate<VirtualFileSystem> action) {
        if (!hasDisk()) {
            appendConsole("[ERRO] Sem disco! Use Shift + clique direito no computador para inserir um Disco de Memoria.");
            return false;
        }
        VirtualFileSystem dVfs = getDiskVfsSnapshot();
        boolean ok = action.test(dVfs);
        saveDiskVfs(dVfs);
        filesDirty = true;
        return ok;
    }

    public void handleSaveFile(String path, String content) {
        mutateDisk(v -> v.writeFile(path, content));
        activeFile = path;
    }

    public void handleCreateFile(String path) {
        mutateDisk(v -> v.exists(path) || v.writeFile(path, ""));
    }

    public void handleCreateDir(String path) {
        mutateDisk(v -> v.mkdir(path));
    }

    public void handleDeleteEntry(String path) {
        mutateDisk(v -> v.delete(path));
    }

    public void handleRenameEntry(String oldPath, String newPath) {
        mutateDisk(v -> v.rename(oldPath, newPath));
    }

    public void handleRunScript(String path) {
        activeFile = path;
        if (!hasDisk()) {
            appendConsole("[ERRO] O computador precisa de um Disco de Memoria! Use Shift + clique direito para inserir.");
            status = ComputerBlock.Status.ERROR;
            return;
        }
        if (energy.getEnergyStored() < RUN_COST) {
            appendConsole("[ENERGIA] Sem energia FE! Coloque um Gerador de Energia Infinita ao lado.");
            status = ComputerBlock.Status.OFF;
            return;
        }

        String code = readFile(path);
        if (code == null) {
            appendConsole("[ERRO] Arquivo nao encontrado: " + path);
            status = ComputerBlock.Status.ERROR;
            return;
        }

        clearAllRedstone();
        errorLine = -1;
        appendConsole(">>> python " + path);
        vm = new PyVm(this);
        vm.start(path, code);
        if (vm.getState() == PyVm.State.ERROR) {
            status = ComputerBlock.Status.ERROR;
            errorLine = vm.getLastErrorLine();
        } else {
            status = ComputerBlock.Status.RUNNING;
        }
    }

    public void handleStopScript() {
        if (vm != null && vm.getState() == PyVm.State.RUNNING) {
            vm.stop();
            appendConsole("[INFO] Execucao interrompida pelo usuario.");
        }
        clearAllRedstone();
        status = energy.getEnergyStored() >= IDLE_COST ? ComputerBlock.Status.IDLE : ComputerBlock.Status.OFF;
        consoleDirty = true;
    }

    public void handleClearConsole() {
        consoleLines.clear();
        consoleDirty = true;
    }

    private void appendConsole(String line) {
        if (line == null) return;
        for (String part : line.split("\n", -1)) {
            consoleLines.add(part);
            while (consoleLines.size() > MAX_CONSOLE_LINES) {
                consoleLines.remove(0);
            }
        }
        consoleDirty = true;
    }

    // ==================== PyHost IMPLEMENTATION ====================

    @Override
    public void print(String text) {
        appendConsole(text);
    }

    @Override
    public long getGameTicks() {
        return level != null ? level.getGameTime() : 0L;
    }

    @Override
    public String readFile(String path) {
        if (!hasDisk()) return null;
        return getDiskVfsSnapshot().readFile(path);
    }

    @Override
    public void writeFile(String path, String content) {
        mutateDisk(v -> v.writeFile(path, content));
    }

    @Override
    public boolean fileExists(String path) {
        return hasDisk() && getDiskVfsSnapshot().exists(path);
    }

    @Override
    public Map<String, PyModule> getExtraModules() {
        Map<String, PyModule> mods = new LinkedHashMap<>();
        mods.put("computer", buildComputerModule());
        mods.put("monitor", buildMonitorModule());
        mods.put("disk", buildDiskModule());
        mods.put("redstone", buildRedstoneModule());
        mods.put("wireless", buildWirelessModule());
        return mods;
    }

    private PyModule buildComputerModule() {
        PyModule mod = new PyModule("computer");
        mod.addFunc("get_energy", (v, args, kw) -> new PyInt(energy.getEnergyStored()));
        mod.addFunc("get_max_energy", (v, args, kw) -> new PyInt(energy.getMaxEnergyStored()));
        mod.addFunc("get_energy_percent", (v, args, kw) ->
                new PyFloat(energy.getMaxEnergyStored() == 0 ? 0.0 : (100.0 * energy.getEnergyStored() / energy.getMaxEnergyStored())));
        mod.addFunc("get_pos", (v, args, kw) -> new PyTuple(List.of(
                new PyInt(worldPosition.getX()), new PyInt(worldPosition.getY()), new PyInt(worldPosition.getZ()))));
        mod.addFunc("get_time", (v, args, kw) -> new PyInt(level != null ? level.getDayTime() % 24000L : 0L));
        mod.addFunc("has_monitor", (v, args, kw) -> PyBool.of(hasMonitor()));
        mod.addFunc("has_disk", (v, args, kw) -> PyBool.of(hasDisk()));
        return mod;
    }

    private PyModule buildMonitorModule() {
        PyModule mod = new PyModule("monitor");
        mod.addFunc("is_connected", (v, args, kw) -> PyBool.of(hasMonitor()));
        mod.addFunc("get_size", (v, args, kw) -> new PyTuple(List.of(
                new PyInt(MonitorBlockEntity.WIDTH), new PyInt(MonitorBlockEntity.HEIGHT))));
        mod.addFunc("clear", (v, args, kw) -> {
            requireMonitor().clear();
            return PyNone.INSTANCE;
        });
        mod.addFunc("write", (v, args, kw) -> {
            PyStdLib.requireArgs("monitor.write", args, 1, 1);
            requireMonitor().write(args.get(0).toDisplayString());
            return PyNone.INSTANCE;
        });
        mod.addFunc("writeln", (v, args, kw) -> {
            String text = args.isEmpty() ? "" : args.get(0).toDisplayString();
            requireMonitor().writeln(text);
            return PyNone.INSTANCE;
        });
        mod.addFunc("set_cursor", (v, args, kw) -> {
            PyStdLib.requireArgs("monitor.set_cursor", args, 2, 2);
            requireMonitor().setCursor((int) args.get(0).asInt(), (int) args.get(1).asInt());
            return PyNone.INSTANCE;
        });
        mod.addFunc("set_color", (v, args, kw) -> {
            PyStdLib.requireArgs("monitor.set_color", args, 1, 1);
            requireMonitor().setColor(resolveColor(args.get(0)));
            return PyNone.INSTANCE;
        });
        mod.addFunc("set_bg", (v, args, kw) -> {
            PyStdLib.requireArgs("monitor.set_bg", args, 1, 1);
            requireMonitor().setBg(resolveColor(args.get(0)));
            return PyNone.INSTANCE;
        });
        mod.addFunc("fill_rect", (v, args, kw) -> {
            PyStdLib.requireArgs("monitor.fill_rect", args, 5, 5);
            requireMonitor().fillRect(
                    (int) args.get(0).asInt(),
                    (int) args.get(1).asInt(),
                    (int) args.get(2).asInt(),
                    (int) args.get(3).asInt(),
                    resolveColor(args.get(4)));
            return PyNone.INSTANCE;
        });
        return mod;
    }

    private MonitorBlockEntity requireMonitor() {
        MonitorBlockEntity mon = findAdjacentMonitor();
        if (mon == null) {
            throw new PyError("RuntimeError", "Nenhum bloco Monitor conectado ao lado do computador");
        }
        return mon;
    }

    private int resolveColor(PyValue val) {
        if (val instanceof PyInt i) return (int) (i.value & 0xFFFFFF);
        return MonitorBlockEntity.parseColor(val.toDisplayString());
    }

    private PyModule buildDiskModule() {
        PyModule mod = new PyModule("disk");
        mod.addFunc("is_present", (v, args, kw) -> PyBool.of(hasDisk()));
        mod.addFunc("get_label", (v, args, kw) -> {
            requireDiskInserted();
            return new PyString(getDiskLabel());
        });
        mod.addFunc("set_label", (v, args, kw) -> {
            PyStdLib.requireArgs("disk.set_label", args, 1, 1);
            requireDiskInserted();
            setDiskLabel(args.get(0).asString());
            return PyNone.INSTANCE;
        });
        mod.addFunc("list", (v, args, kw) -> {
            requireDiskInserted();
            String dir = args.isEmpty() ? "" : args.get(0).asString();
            List<PyValue> items = new ArrayList<>();
            for (String entry : getDiskVfsSnapshot().list(dir)) {
                items.add(new PyString(entry));
            }
            return new PyList(items);
        });
        mod.addFunc("read", (v, args, kw) -> {
            PyStdLib.requireArgs("disk.read", args, 1, 1);
            requireDiskInserted();
            String path = args.get(0).asString();
            String content = getDiskVfsSnapshot().readFile(path);
            if (content == null) throw new PyError("FileNotFoundError", "Arquivo nao encontrado no disco: " + path);
            return new PyString(content);
        });
        mod.addFunc("write", (v, args, kw) -> {
            PyStdLib.requireArgs("disk.write", args, 2, 2);
            requireDiskInserted();
            VirtualFileSystem dVfs = getDiskVfsSnapshot();
            dVfs.writeFile(args.get(0).asString(), args.get(1).toDisplayString());
            saveDiskVfs(dVfs);
            filesDirty = true;
            return PyNone.INSTANCE;
        });
        mod.addFunc("delete", (v, args, kw) -> {
            PyStdLib.requireArgs("disk.delete", args, 1, 1);
            requireDiskInserted();
            VirtualFileSystem dVfs = getDiskVfsSnapshot();
            boolean ok = dVfs.delete(args.get(0).asString());
            saveDiskVfs(dVfs);
            filesDirty = true;
            return PyBool.of(ok);
        });
        mod.addFunc("mkdir", (v, args, kw) -> {
            PyStdLib.requireArgs("disk.mkdir", args, 1, 1);
            requireDiskInserted();
            VirtualFileSystem dVfs = getDiskVfsSnapshot();
            dVfs.mkdir(args.get(0).asString());
            saveDiskVfs(dVfs);
            filesDirty = true;
            return PyNone.INSTANCE;
        });
        mod.addFunc("exists", (v, args, kw) -> {
            PyStdLib.requireArgs("disk.exists", args, 1, 1);
            requireDiskInserted();
            return PyBool.of(getDiskVfsSnapshot().exists(args.get(0).asString()));
        });
        return mod;
    }

    private void requireDiskInserted() {
        if (!hasDisk()) {
            throw new PyError("RuntimeError", "Nenhum Disco de Memoria inserido no computador");
        }
    }

    private PyModule buildRedstoneModule() {
        PyModule mod = new PyModule("redstone");
        mod.addFunc("set_output", (v, args, kw) -> {
            PyStdLib.requireArgs("redstone.set_output", args, 2, 2);
            Direction dir = parseSide(args.get(0).asString());
            int levelVal = (int) Math.max(0, Math.min(15, args.get(1).asInt()));
            setRedstoneOutput(dir, levelVal);
            return PyNone.INSTANCE;
        });
        mod.addFunc("get_output", (v, args, kw) -> {
            PyStdLib.requireArgs("redstone.get_output", args, 1, 1);
            return new PyInt(getRedstoneOutput(parseSide(args.get(0).asString())));
        });
        mod.addFunc("get_input", (v, args, kw) -> {
            PyStdLib.requireArgs("redstone.get_input", args, 1, 1);
            Direction dir = parseSide(args.get(0).asString());
            if (level == null) return new PyInt(0);
            return new PyInt(level.getSignal(worldPosition.relative(dir), dir));
        });
        mod.addFunc("clear", (v, args, kw) -> {
            clearAllRedstone();
            return PyNone.INSTANCE;
        });
        return mod;
    }

    private PyModule buildWirelessModule() {
        PyModule mod = new PyModule("wireless");
        mod.addValue("redstone_relay", buildRedstoneRelayClass());
        mod.addValue("inventory_relay", buildInventoryRelayClass());
        mod.addValue("entity_relay", buildEntityRelayClass());
        return mod;
    }

    private PyClass buildRedstoneRelayClass() {
        Map<String, PyValue> members = new LinkedHashMap<>();

        members.put("__init__", new PyNativeFunction("redstone_relay.__init__", (vm, args, kw) -> {
            if (args.size() != 2) {
                throw new PyError("TypeError", "redstone_relay(name) espera 1 argumento: name");
            }
            PyInstance self = (PyInstance) args.get(0);
            String connName = args.get(1).asString();
            Integer relayId = getRelayIdFor(connName);
            if (relayId == null) {
                throw new PyError("ValueError", "Conexao wireless '" + connName + "' nao encontrada no Modulo de Internet");
            }
            self.fields.put("_name", new PyString(connName));
            self.fields.put("_relay_id", new PyInt(relayId));
            return PyNone.INSTANCE;
        }));

        members.put("is_online", new PyNativeFunction("redstone_relay.is_online", (vm, args, kw) -> {
            PyInstance self = (PyInstance) args.get(0);
            return PyBool.of(resolveRedstoneRelayFor(self) != null);
        }));

        members.put("get_signal", new PyNativeFunction("redstone_relay.get_signal", (vm, args, kw) -> {
            PyInstance self = (PyInstance) args.get(0);
            return PyBool.of(requireRedstoneRelayFor(self).getInputSignal() > 0);
        }));

        members.put("get_value_of_signal", new PyNativeFunction("redstone_relay.get_value_of_signal", (vm, args, kw) -> {
            PyInstance self = (PyInstance) args.get(0);
            return new PyInt(requireRedstoneRelayFor(self).getInputSignal());
        }));

        members.put("set_signal", new PyNativeFunction("redstone_relay.set_signal", (vm, args, kw) -> {
            if (args.size() < 1 || args.size() > 2) {
                throw new PyError("TypeError", "set_signal(value=15) espera 0 ou 1 argumento");
            }
            PyInstance self = (PyInstance) args.get(0);
            int val = args.size() == 2 ? (int) args.get(1).asInt() : 15;
            if (val < 0 || val > 15) {
                throw new PyError("ValueError", "Forca do sinal deve ser entre 0 e 15 (recebido " + val + ")");
            }
            requireRedstoneRelayFor(self).setOutputSignal(val);
            return PyNone.INSTANCE;
        }));

        return new PyClass("redstone_relay", members);
    }

    private PyClass buildInventoryRelayClass() {
        Map<String, PyValue> members = new LinkedHashMap<>();

        members.put("__init__", new PyNativeFunction("inventory_relay.__init__", (vm, args, kw) -> {
            if (args.size() != 2) {
                throw new PyError("TypeError", "inventory_relay(name) espera 1 argumento: name");
            }
            PyInstance self = (PyInstance) args.get(0);
            String connName = args.get(1).asString();
            Integer relayId = getRelayIdFor(connName);
            if (relayId == null) {
                throw new PyError("ValueError", "Conexao wireless '" + connName + "' nao encontrada no Modulo de Internet");
            }
            self.fields.put("_name", new PyString(connName));
            self.fields.put("_relay_id", new PyInt(relayId));
            return PyNone.INSTANCE;
        }));

        members.put("is_online", new PyNativeFunction("inventory_relay.is_online", (vm, args, kw) -> {
            PyInstance self = (PyInstance) args.get(0);
            return PyBool.of(resolveInventoryRelayFor(self) != null);
        }));

        members.put("get_items", new PyNativeFunction("inventory_relay.get_items", (vm, args, kw) -> {
            PyInstance self = (PyInstance) args.get(0);
            WirelessInventoryRelayBlockEntity relay = requireInventoryRelayFor(self);
            List<PyValue> list = new ArrayList<>();
            for (WirelessInventoryRelayBlockEntity.ItemInfo info : relay.getItems()) {
                PyDict d = new PyDict();
                d.put(new PyString("name"), new PyString(info.name()));
                d.put(new PyString("id"), new PyString(info.id()));
                d.put(new PyString("value"), new PyInt(info.value()));
                d.put(new PyString("count"), new PyInt(info.value()));
                d.put(new PyString("max_stack"), new PyInt(info.maxStack()));
                d.put(new PyString("durability"), info.durability() != null ? new PyInt(info.durability()) : PyNone.INSTANCE);
                d.put(new PyString("max_durability"), info.maxDurability() != null ? new PyInt(info.maxDurability()) : PyNone.INSTANCE);
                d.put(new PyString("damage"), new PyInt(info.damage()));
                d.put(new PyString("enchanted"), PyBool.of(info.enchanted()));
                List<PyValue> enchs = new ArrayList<>();
                for (String en : info.enchantments()) enchs.add(new PyString(en));
                d.put(new PyString("enchantments"), new PyList(enchs));
                list.add(d);
            }
            return new PyList(list);
        }));

        members.put("get_quantity", new PyNativeFunction("inventory_relay.get_quantity", (vm, args, kw) -> {
            PyStdLib.requireArgs("inventory_relay.get_quantity", args, 2, 2);
            PyInstance self = (PyInstance) args.get(0);
            return new PyInt(requireInventoryRelayFor(self).getQuantity(args.get(1).asString()));
        }));

        return new PyClass("inventory_relay", members);
    }

    @Nullable
    private WirelessRedstoneRelayBlockEntity resolveRedstoneRelayFor(PyInstance self) {
        PyValue nameVal = self.fields.get("_name");
        if (nameVal == null) return null;
        Integer currentId = getRelayIdFor(nameVal.asString());
        return currentId == null ? null : resolveRedstoneRelay(currentId);
    }

    private WirelessRedstoneRelayBlockEntity requireRedstoneRelayFor(PyInstance self) {
        String name = self.fields.get("_name").asString();
        Integer relayId = getRelayIdFor(name);
        if (relayId == null) {
            throw new PyError("RuntimeError", "Conexao wireless '" + name + "' foi removida do Modulo de Internet");
        }
        WirelessRedstoneRelayBlockEntity relay = resolveRedstoneRelay(relayId);
        if (relay == null) {
            throw new PyError("RuntimeError", "Relay wireless #" + relayId + " ('" + name + "') esta offline ou nao encontrado");
        }
        return relay;
    }

    @Nullable
    private WirelessInventoryRelayBlockEntity resolveInventoryRelayFor(PyInstance self) {
        PyValue nameVal = self.fields.get("_name");
        if (nameVal == null) return null;
        Integer currentId = getRelayIdFor(nameVal.asString());
        return currentId == null ? null : resolveInventoryRelay(currentId);
    }

    private WirelessInventoryRelayBlockEntity requireInventoryRelayFor(PyInstance self) {
        String name = self.fields.get("_name").asString();
        Integer relayId = getRelayIdFor(name);
        if (relayId == null) {
            throw new PyError("RuntimeError", "Conexao wireless '" + name + "' foi removida do Modulo de Internet");
        }
        WirelessInventoryRelayBlockEntity relay = resolveInventoryRelay(relayId);
        if (relay == null) {
            throw new PyError("RuntimeError", "Inventory Relay wireless #" + relayId + " ('" + name + "') esta offline ou nao encontrado");
        }
        return relay;
    }

    private PyClass buildEntityRelayClass() {
        Map<String, PyValue> members = new LinkedHashMap<>();

        members.put("__init__", new PyNativeFunction("entity_relay.__init__", (vm, args, kw) -> {
            if (args.size() < 2 || args.size() > 3) {
                throw new PyError("TypeError", "entity_relay(name, scan_radius=8) espera 1 ou 2 argumentos");
            }
            PyInstance self = (PyInstance) args.get(0);
            String connName = args.get(1).asString();
            double radius = WirelessEntityRelayBlockEntity.DEFAULT_SCAN_RADIUS;
            if (args.size() == 3) {
                radius = args.get(2).asDouble();
            } else if (kw.containsKey("scan_radius")) {
                radius = kw.get("scan_radius").asDouble();
            }
            if (radius < 1.0 || radius > WirelessEntityRelayBlockEntity.MAX_SCAN_RADIUS) {
                throw new PyError("ValueError", "scan_radius deve estar entre 1 e "
                        + (int) WirelessEntityRelayBlockEntity.MAX_SCAN_RADIUS);
            }
            Integer relayId = getRelayIdFor(connName);
            if (relayId == null) {
                throw new PyError("ValueError", "Conexao wireless '" + connName + "' nao encontrada no Modulo de Internet");
            }
            self.fields.put("_name", new PyString(connName));
            self.fields.put("_relay_id", new PyInt(relayId));
            self.fields.put("_scan_radius", new PyFloat(radius));
            return PyNone.INSTANCE;
        }));

        members.put("is_online", new PyNativeFunction("entity_relay.is_online", (vm, args, kw) -> {
            PyInstance self = (PyInstance) args.get(0);
            return PyBool.of(resolveEntityRelayFor(self) != null);
        }));

        members.put("get_entities", new PyNativeFunction("entity_relay.get_entities", (vm, args, kw) -> {
            PyInstance self = (PyInstance) args.get(0);
            WirelessEntityRelayBlockEntity relay = requireEntityRelayFor(self);
            double radius = self.fields.containsKey("_scan_radius")
                    ? self.fields.get("_scan_radius").asDouble()
                    : WirelessEntityRelayBlockEntity.DEFAULT_SCAN_RADIUS;
            List<PyValue> list = new ArrayList<>();
            for (WirelessEntityRelayBlockEntity.EntityInfo info : relay.getEntities(radius)) {
                PyDict d = new PyDict();
                d.put(new PyString("name"), new PyString(info.name()));
                d.put(new PyString("id"), new PyString(info.id()));
                d.put(new PyString("value"), new PyInt(info.value()));
                d.put(new PyString("count"), new PyInt(info.value()));
                list.add(d);
            }
            return new PyList(list);
        }));

        members.put("get_entitie", new PyNativeFunction("entity_relay.get_entitie", (vm, args, kw) -> {
            PyStdLib.requireArgs("entity_relay.get_entitie", args, 2, 2);
            PyInstance self = (PyInstance) args.get(0);
            double radius = self.fields.containsKey("_scan_radius")
                    ? self.fields.get("_scan_radius").asDouble()
                    : WirelessEntityRelayBlockEntity.DEFAULT_SCAN_RADIUS;
            return new PyInt(requireEntityRelayFor(self).getEntityCount(args.get(1).asString(), radius));
        }));

        return new PyClass("entity_relay", members);
    }

    @Nullable
    private WirelessEntityRelayBlockEntity resolveEntityRelayFor(PyInstance self) {
        PyValue nameVal = self.fields.get("_name");
        if (nameVal == null) return null;
        Integer currentId = getRelayIdFor(nameVal.asString());
        return currentId == null ? null : resolveEntityRelay(currentId);
    }

    private WirelessEntityRelayBlockEntity requireEntityRelayFor(PyInstance self) {
        String name = self.fields.get("_name").asString();
        Integer relayId = getRelayIdFor(name);
        if (relayId == null) {
            throw new PyError("RuntimeError", "Conexao wireless '" + name + "' foi removida do Modulo de Internet");
        }
        WirelessEntityRelayBlockEntity relay = resolveEntityRelay(relayId);
        if (relay == null) {
            throw new PyError("RuntimeError", "Entity Relay wireless #" + relayId + " ('" + name + "') esta offline ou nao encontrado");
        }
        return relay;
    }

    private Direction parseSide(String name) {
        Direction front = getBlockState().hasProperty(ComputerBlock.FACING)
                ? getBlockState().getValue(ComputerBlock.FACING)
                : Direction.NORTH;
        return switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "front", "frente" -> front;
            case "back", "tras" -> front.getOpposite();
            case "left", "esquerda" -> front.getClockWise();
            case "right", "direita" -> front.getCounterClockWise();
            case "top", "up", "cima" -> Direction.UP;
            case "bottom", "down", "baixo" -> Direction.DOWN;
            case "north", "norte" -> Direction.NORTH;
            case "south", "sul" -> Direction.SOUTH;
            case "east", "leste" -> Direction.EAST;
            case "west", "oeste" -> Direction.WEST;
            default -> throw new PyError("ValueError", "Lado redstone invalido: '" + name + "'");
        };
    }

    private void setRedstoneOutput(Direction dir, int power) {
        int idx = dir.get3DDataValue();
        if (redstoneOutputs[idx] != power) {
            redstoneOutputs[idx] = power;
            setChanged();
            if (level != null && !level.isClientSide) {
                level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
                level.updateNeighborsAt(worldPosition.relative(dir), getBlockState().getBlock());
            }
        }
    }

    private void clearAllRedstone() {
        boolean any = false;
        for (int i = 0; i < 6; i++) {
            if (redstoneOutputs[i] != 0) {
                redstoneOutputs[i] = 0;
                any = true;
            }
        }
        if (any && level != null && !level.isClientSide) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }
    }

    // ==================== PERSISTENCE ====================

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Energy", energy.getEnergyStored());
        tag.putString("ActiveFile", activeFile);
        tag.putIntArray("Redstone", Arrays.copyOf(redstoneOutputs, 6));
        if (!disk.isEmpty()) {
            tag.put("Disk", disk.save(registries));
        }
        CompoundTag conns = new CompoundTag();
        for (Map.Entry<String, Integer> e : wirelessConnections.entrySet()) {
            conns.putInt(e.getKey(), e.getValue());
        }
        tag.put("WirelessConnections", conns);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.setEnergy(tag.getInt("Energy"));
        if (tag.contains("ActiveFile")) activeFile = tag.getString("ActiveFile");
        int[] rs = tag.getIntArray("Redstone");
        if (rs.length == 6) System.arraycopy(rs, 0, redstoneOutputs, 0, 6);
        if (tag.contains("Disk")) {
            this.disk = ItemStack.parseOptional(registries, tag.getCompound("Disk"));
        } else {
            this.disk = ItemStack.EMPTY;
        }
        wirelessConnections.clear();
        if (tag.contains("WirelessConnections")) {
            CompoundTag conns = tag.getCompound("WirelessConnections");
            for (String key : conns.getAllKeys()) {
                int id = conns.getInt(key);
                if (id > 0) wirelessConnections.put(key, id);
            }
        }
    }
}
