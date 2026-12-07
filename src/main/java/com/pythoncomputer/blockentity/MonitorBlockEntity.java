package com.pythoncomputer.blockentity;

import com.pythoncomputer.block.MonitorBlock;
import com.pythoncomputer.registry.ModBlockEntities;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

public class MonitorBlockEntity extends BlockEntity {
    public static final int WIDTH = 32;
    public static final int HEIGHT = 14;
    public static final int CELLS = WIDTH * HEIGHT;
    public static final int DEFAULT_FG = 0xE6EDF3;
    public static final int DEFAULT_BG = 0x0B1018;

    private final ModEnergyStorage energy = new ModEnergyStorage(5_000, 500, 0, this::setChanged);
    private final char[] chars = new char[CELLS];
    private final int[] fgColors = new int[CELLS];
    private final int[] bgColors = new int[CELLS];

    private int cursorX = 0;
    private int cursorY = 0;
    private int activeFg = DEFAULT_FG;
    private int activeBg = DEFAULT_BG;
    private boolean dirtyRender = false;
    private int poweredByComputerTicks = 0;

    public MonitorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MONITOR_BE.get(), pos, state);
        clearInternal();
    }

    public IEnergyStorage getEnergyStorage() {
        return energy;
    }

    public int getEnergyStored() {
        return energy.getEnergyStored();
    }

    public int getMaxEnergyStored() {
        return energy.getMaxEnergyStored();
    }

    public boolean isPowered() {
        return energy.getEnergyStored() > 0 || poweredByComputerTicks > 0;
    }

    public void pulseComputerPower() {
        this.poweredByComputerTicks = 10;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MonitorBlockEntity be) {
        if (be.poweredByComputerTicks > 0) {
            be.poweredByComputerTicks--;
        } else if (be.energy.getEnergyStored() > 0) {
            be.energy.consumeInternal(2);
        }

        boolean lit = be.isPowered();
        if (state.getValue(MonitorBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(MonitorBlock.LIT, lit), Block.UPDATE_ALL);
        }

        if (be.dirtyRender) {
            be.dirtyRender = false;
            be.setChanged();
            level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), Block.UPDATE_CLIENTS);
        }
    }

    private void clearInternal() {
        Arrays.fill(chars, ' ');
        Arrays.fill(fgColors, DEFAULT_FG);
        Arrays.fill(bgColors, DEFAULT_BG);
        cursorX = 0;
        cursorY = 0;
    }

    public void clear() {
        Arrays.fill(chars, ' ');
        Arrays.fill(fgColors, activeFg);
        Arrays.fill(bgColors, activeBg);
        cursorX = 0;
        cursorY = 0;
        markDirtyRender();
    }

    public void setCursor(int x, int y) {
        this.cursorX = Math.max(0, Math.min(WIDTH - 1, x));
        this.cursorY = Math.max(0, Math.min(HEIGHT - 1, y));
    }

    public void setColor(int rgb) {
        this.activeFg = rgb & 0xFFFFFF;
    }

    public void setBg(int rgb) {
        this.activeBg = rgb & 0xFFFFFF;
    }

    public void write(String text) {
        if (text == null) return;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                cursorX = 0;
                cursorY++;
                if (cursorY >= HEIGHT) {
                    scrollUp();
                    cursorY = HEIGHT - 1;
                }
                continue;
            }
            if (cursorX >= WIDTH) {
                cursorX = 0;
                cursorY++;
                if (cursorY >= HEIGHT) {
                    scrollUp();
                    cursorY = HEIGHT - 1;
                }
            }
            int idx = cursorY * WIDTH + cursorX;
            chars[idx] = c;
            fgColors[idx] = activeFg;
            bgColors[idx] = activeBg;
            cursorX++;
        }
        markDirtyRender();
    }

    public void writeln(String text) {
        write((text == null ? "" : text) + "\n");
    }

    public void fillRect(int x, int y, int w, int h, int rgb) {
        int col = rgb & 0xFFFFFF;
        int x0 = Math.max(0, x);
        int y0 = Math.max(0, y);
        int x1 = Math.min(WIDTH, x + w);
        int y1 = Math.min(HEIGHT, y + h);
        for (int row = y0; row < y1; row++) {
            for (int cx = x0; cx < x1; cx++) {
                int idx = row * WIDTH + cx;
                chars[idx] = ' ';
                bgColors[idx] = col;
            }
        }
        markDirtyRender();
    }

    private void scrollUp() {
        System.arraycopy(chars, WIDTH, chars, 0, CELLS - WIDTH);
        System.arraycopy(fgColors, WIDTH, fgColors, 0, CELLS - WIDTH);
        System.arraycopy(bgColors, WIDTH, bgColors, 0, CELLS - WIDTH);
        int lastRow = CELLS - WIDTH;
        Arrays.fill(chars, lastRow, CELLS, ' ');
        Arrays.fill(fgColors, lastRow, CELLS, activeFg);
        Arrays.fill(bgColors, lastRow, CELLS, activeBg);
    }

    private void markDirtyRender() {
        this.dirtyRender = true;
        setChanged();
    }

    public char getCharAt(int x, int y) {
        return chars[y * WIDTH + x];
    }

    public int getFgAt(int x, int y) {
        return fgColors[y * WIDTH + x];
    }

    public int getBgAt(int x, int y) {
        return bgColors[y * WIDTH + x];
    }

    public static int parseColor(String name) {
        if (name == null) return DEFAULT_FG;
        String clean = name.trim().toLowerCase(Locale.ROOT);
        if (clean.startsWith("#")) {
            try {
                return Integer.parseInt(clean.substring(1), 16) & 0xFFFFFF;
            } catch (NumberFormatException ignored) {
            }
        }
        return switch (clean) {
            case "black", "preto" -> 0x0B1018;
            case "white", "branco" -> 0xF0F6FC;
            case "red", "vermelho" -> 0xFF5555;
            case "green", "verde" -> 0x3FB950;
            case "lime", "lima" -> 0x56D364;
            case "blue", "azul" -> 0x1F6FEB;
            case "navy", "azul_escuro" -> 0x0D1B2A;
            case "cyan", "ciano" -> 0x39C5CF;
            case "yellow", "amarelo" -> 0xF2CC60;
            case "orange", "laranja" -> 0xF0883E;
            case "purple", "roxo" -> 0xA371F7;
            case "magenta", "pink", "rosa" -> 0xF778BA;
            case "gray", "grey", "cinza" -> 0x8B949E;
            case "dark_gray", "cinza_escuro" -> 0x21262D;
            default -> DEFAULT_FG;
        };
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Energy", energy.getEnergyStored());
        tag.putString("Chars", new String(chars));
        tag.putIntArray("Fg", fgColors);
        tag.putIntArray("Bg", bgColors);
        tag.putInt("CursorX", cursorX);
        tag.putInt("CursorY", cursorY);
        tag.putInt("ActiveFg", activeFg);
        tag.putInt("ActiveBg", activeBg);
        tag.putBoolean("CompPower", poweredByComputerTicks > 0);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.setEnergy(tag.getInt("Energy"));
        if (tag.contains("Chars")) {
            String s = tag.getString("Chars");
            for (int i = 0; i < CELLS; i++) {
                chars[i] = i < s.length() ? s.charAt(i) : ' ';
            }
        }
        int[] fgs = tag.getIntArray("Fg");
        if (fgs.length == CELLS) System.arraycopy(fgs, 0, fgColors, 0, CELLS);
        int[] bgs = tag.getIntArray("Bg");
        if (bgs.length == CELLS) System.arraycopy(bgs, 0, bgColors, 0, CELLS);
        cursorX = tag.getInt("CursorX");
        cursorY = tag.getInt("CursorY");
        if (tag.contains("ActiveFg")) activeFg = tag.getInt("ActiveFg");
        if (tag.contains("ActiveBg")) activeBg = tag.getInt("ActiveBg");
        poweredByComputerTicks = tag.getBoolean("CompPower") ? 10 : 0;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
