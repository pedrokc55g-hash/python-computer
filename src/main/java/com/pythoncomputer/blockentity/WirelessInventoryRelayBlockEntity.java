package com.pythoncomputer.blockentity;

import com.pythoncomputer.block.WirelessInventoryRelayBlock;
import com.pythoncomputer.registry.ModBlockEntities;
import com.pythoncomputer.wireless.WirelessRelaySavedData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

public class WirelessInventoryRelayBlockEntity extends BlockEntity {
    public record ItemInfo(
            String name,
            String id,
            int value,
            int maxStack,
            @Nullable Integer durability,
            @Nullable Integer maxDurability,
            int damage,
            boolean enchanted,
            List<String> enchantments
    ) {}

    private int relayId = 0;

    public WirelessInventoryRelayBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRELESS_INVENTORY_RELAY_BE.get(), pos, state);
    }

    public int getRelayId() {
        return relayId;
    }

    public void ensureRegistered(ServerLevel level) {
        WirelessRelaySavedData data = WirelessRelaySavedData.get(level.getServer());
        GlobalPos gp = GlobalPos.of(level.dimension(), worldPosition);
        if (relayId <= 0) {
            relayId = data.allocateId(gp);
            setChanged();
        } else {
            data.register(relayId, gp);
        }
    }

    public void unregister(ServerLevel level) {
        if (relayId > 0) {
            WirelessRelaySavedData.get(level.getServer()).unregister(relayId, worldPosition);
        }
    }

    @Nullable
    public IItemHandler findAttachedInventory() {
        if (level == null) return null;
        Direction attachedDir = getAttachedDirection(getBlockState());
        IItemHandler primary = level.getCapability(
                Capabilities.ItemHandler.BLOCK,
                worldPosition.relative(attachedDir),
                attachedDir.getOpposite()
        );
        if (primary != null) return primary;

        for (Direction dir : Direction.values()) {
            if (dir == attachedDir) continue;
            IItemHandler handler = level.getCapability(
                    Capabilities.ItemHandler.BLOCK,
                    worldPosition.relative(dir),
                    dir.getOpposite()
            );
            if (handler != null) return handler;
        }
        return null;
    }

    private static Direction getAttachedDirection(BlockState state) {
        if (!state.hasProperty(WirelessInventoryRelayBlock.FACE)) return Direction.DOWN;
        AttachFace face = state.getValue(WirelessInventoryRelayBlock.FACE);
        if (face == AttachFace.FLOOR) return Direction.DOWN;
        if (face == AttachFace.CEILING) return Direction.UP;
        return state.getValue(WirelessInventoryRelayBlock.FACING).getOpposite();
    }

    public List<ItemInfo> getItems() {
        IItemHandler handler = findAttachedInventory();
        if (handler == null) return List.of();
        Map<String, ItemInfo> grouped = new LinkedHashMap<>();
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            String displayName = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
            String regId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            Integer dur = null;
            Integer maxDur = null;
            int dmg = 0;
            if (stack.isDamageableItem()) {
                maxDur = stack.getMaxDamage();
                dmg = stack.getDamageValue();
                dur = Math.max(0, maxDur - dmg);
            }
            boolean enchanted = stack.isEnchanted();
            List<String> enchList = new ArrayList<>();
            if (enchanted) {
                ItemEnchantments enchs = stack.getTagEnchantments();
                for (it.unimi.dsi.fastutil.objects.Object2IntMap.Entry<Holder<Enchantment>> e : enchs.entrySet()) {
                    String eName = e.getKey().unwrapKey()
                            .map(k -> k.location().getPath())
                            .orElse("unknown");
                    enchList.add(eName + " " + e.getIntValue());
                }
                enchList.sort(String::compareTo);
            }
            String groupKey = regId + "|" + displayName + "|" + dmg + "|" + String.join(",", enchList);
            ItemInfo existing = grouped.get(groupKey);
            if (existing != null) {
                grouped.put(groupKey, new ItemInfo(
                        existing.name(),
                        existing.id(),
                        existing.value() + stack.getCount(),
                        existing.maxStack(),
                        existing.durability(),
                        existing.maxDurability(),
                        existing.damage(),
                        existing.enchanted(),
                        existing.enchantments()
                ));
            } else {
                grouped.put(groupKey, new ItemInfo(
                        displayName,
                        regId,
                        stack.getCount(),
                        stack.getMaxStackSize(),
                        dur,
                        maxDur,
                        dmg,
                        enchanted,
                        enchList
                ));
            }
        }
        return new ArrayList<>(grouped.values());
    }

    public int getQuantity(String targetId) {
        if (targetId == null || targetId.isBlank()) return 0;
        String q = targetId.trim().toLowerCase(Locale.ROOT);
        int total = 0;
        for (ItemInfo info : getItems()) {
            String fullId = info.id().toLowerCase(Locale.ROOT);
            String shortId = fullId.contains(":") ? fullId.substring(fullId.indexOf(':') + 1) : fullId;
            if (fullId.equals(q) || shortId.equals(q)) {
                total += info.value();
            }
        }
        return total;
    }

    public void updateActiveState() {
        if (level == null || level.isClientSide) return;
        boolean active = findAttachedInventory() != null;
        BlockState st = getBlockState();
        if (st.getBlock() instanceof WirelessInventoryRelayBlock && st.getValue(WirelessInventoryRelayBlock.ACTIVE) != active) {
            level.setBlock(worldPosition, st.setValue(WirelessInventoryRelayBlock.ACTIVE, active), Block.UPDATE_ALL);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WirelessInventoryRelayBlockEntity be) {
        if (level instanceof ServerLevel sl) {
            if (be.relayId <= 0) {
                be.ensureRegistered(sl);
            }
            be.updateActiveState();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("RelayId", relayId);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        relayId = tag.getInt("RelayId");
    }
}
