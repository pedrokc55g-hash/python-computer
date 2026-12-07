package com.pythoncomputer.wireless;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * World-global registry for Wireless Redstone Relays.
 * Assigns strictly incremental unique integer IDs (1, 2, 3...) and tracks their GlobalPos.
 */
public class WirelessRelaySavedData extends SavedData {
    private static final String DATA_NAME = "pythoncomputer_wireless_relays";

    private int nextId = 1;
    private final Map<Integer, GlobalPos> relays = new LinkedHashMap<>();

    public WirelessRelaySavedData() {}

    public static WirelessRelaySavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(WirelessRelaySavedData::new, WirelessRelaySavedData::load),
                DATA_NAME
        );
    }

    public int allocateId(GlobalPos pos) {
        int id = nextId++;
        relays.put(id, pos);
        setDirty();
        return id;
    }

    public void register(int id, GlobalPos pos) {
        if (id <= 0) return;
        if (id >= nextId) nextId = id + 1;
        GlobalPos prev = relays.get(id);
        if (!pos.equals(prev)) {
            relays.put(id, pos);
            setDirty();
        }
    }

    public void unregister(int id, BlockPos expectedPos) {
        GlobalPos existing = relays.get(id);
        if (existing != null && existing.pos().equals(expectedPos)) {
            relays.remove(id);
            setDirty();
        }
    }

    @Nullable
    public GlobalPos getRelayPos(int id) {
        return relays.get(id);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("NextId", nextId);
        ListTag list = new ListTag();
        for (Map.Entry<Integer, GlobalPos> e : relays.entrySet()) {
            CompoundTag item = new CompoundTag();
            item.putInt("Id", e.getKey());
            GlobalPos gp = e.getValue();
            item.putString("Dim", gp.dimension().location().toString());
            item.putLong("Pos", gp.pos().asLong());
            list.add(item);
        }
        tag.put("Relays", list);
        return tag;
    }

    private static WirelessRelaySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        WirelessRelaySavedData data = new WirelessRelaySavedData();
        data.nextId = Math.max(1, tag.getInt("NextId"));
        if (tag.contains("Relays", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Relays", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag item = list.getCompound(i);
                int id = item.getInt("Id");
                ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION,
                        ResourceLocation.parse(item.getString("Dim")));
                BlockPos pos = BlockPos.of(item.getLong("Pos"));
                if (id > 0) {
                    data.relays.put(id, GlobalPos.of(dim, pos));
                    if (id >= data.nextId) data.nextId = id + 1;
                }
            }
        }
        return data;
    }
}
