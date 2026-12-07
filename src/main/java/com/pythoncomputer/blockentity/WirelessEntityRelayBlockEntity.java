package com.pythoncomputer.blockentity;

import com.pythoncomputer.block.WirelessEntityRelayBlock;
import com.pythoncomputer.registry.ModBlockEntities;
import com.pythoncomputer.wireless.WirelessRelaySavedData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public class WirelessEntityRelayBlockEntity extends BlockEntity {
    public static final double DEFAULT_SCAN_RADIUS = 8.0;
    public static final double MAX_SCAN_RADIUS = 64.0;

    public record EntityInfo(String name, String id, int value) {}

    private int relayId = 0;

    public WirelessEntityRelayBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRELESS_ENTITY_RELAY_BE.get(), pos, state);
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

    public List<EntityInfo> getEntities() {
        return getEntities(DEFAULT_SCAN_RADIUS);
    }

    public List<EntityInfo> getEntities(double radius) {
        if (level == null) return List.of();
        double r = Math.max(1.0, Math.min(MAX_SCAN_RADIUS, radius));
        AABB box = new AABB(worldPosition).inflate(r);
        List<LivingEntity> found = level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
        Map<String, EntityInfo> grouped = new LinkedHashMap<>();

        for (LivingEntity ent : found) {
            String regId = BuiltInRegistries.ENTITY_TYPE.getKey(ent.getType()).toString();
            String name = ent.getType().getDescription().getString().toLowerCase(Locale.ROOT);
            EntityInfo existing = grouped.get(regId);
            if (existing != null) {
                grouped.put(regId, new EntityInfo(existing.name(), existing.id(), existing.value() + 1));
            } else {
                grouped.put(regId, new EntityInfo(name, regId, 1));
            }
        }
        return new ArrayList<>(grouped.values());
    }

    public int getEntityCount(String targetId) {
        return getEntityCount(targetId, DEFAULT_SCAN_RADIUS);
    }

    public int getEntityCount(String targetId, double radius) {
        if (targetId == null || targetId.isBlank()) return 0;
        String q = targetId.trim().toLowerCase(Locale.ROOT);
        int total = 0;
        for (EntityInfo info : getEntities(radius)) {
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
        boolean active = !getEntities().isEmpty();
        BlockState st = getBlockState();
        if (st.getBlock() instanceof WirelessEntityRelayBlock && st.getValue(WirelessEntityRelayBlock.ACTIVE) != active) {
            level.setBlock(worldPosition, st.setValue(WirelessEntityRelayBlock.ACTIVE, active), Block.UPDATE_ALL);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WirelessEntityRelayBlockEntity be) {
        if (level instanceof ServerLevel sl) {
            if (be.relayId <= 0) {
                be.ensureRegistered(sl);
            }
            if (level.getGameTime() % 5 == 0) {
                be.updateActiveState();
            }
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
