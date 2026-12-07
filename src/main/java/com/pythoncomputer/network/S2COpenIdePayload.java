package com.pythoncomputer.network;

import com.pythoncomputer.PythonComputerMod;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record S2COpenIdePayload(
        BlockPos pos,
        int energy,
        int maxEnergy,
        int statusOrdinal,
        int errorLine,
        boolean hasMonitor,
        boolean hasDisk,
        String diskLabel,
        String activeFile,
        Map<String, String> diskFiles,
        List<String> diskDirs,
        List<String> consoleLines
) implements CustomPacketPayload {

    public static final Type<S2COpenIdePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PythonComputerMod.MOD_ID, "open_ide"));

    public static final StreamCodec<FriendlyByteBuf, S2COpenIdePayload> STREAM_CODEC =
            StreamCodec.of(S2COpenIdePayload::write, S2COpenIdePayload::read);

    private static void write(FriendlyByteBuf buf, S2COpenIdePayload p) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.energy);
        buf.writeVarInt(p.maxEnergy);
        buf.writeVarInt(p.statusOrdinal);
        buf.writeVarInt(p.errorLine);
        buf.writeBoolean(p.hasMonitor);
        buf.writeBoolean(p.hasDisk);
        buf.writeUtf(p.diskLabel, 128);
        buf.writeUtf(p.activeFile, 256);
        writeStringMap(buf, p.diskFiles);
        writeStringList(buf, p.diskDirs);
        writeStringList(buf, p.consoleLines);
    }

    private static S2COpenIdePayload read(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int energy = buf.readVarInt();
        int maxEnergy = buf.readVarInt();
        int statusOrdinal = buf.readVarInt();
        int errorLine = buf.readVarInt();
        boolean hasMonitor = buf.readBoolean();
        boolean hasDisk = buf.readBoolean();
        String diskLabel = buf.readUtf(128);
        String activeFile = buf.readUtf(256);
        Map<String, String> diskFiles = readStringMap(buf);
        List<String> diskDirs = readStringList(buf);
        List<String> consoleLines = readStringList(buf);
        return new S2COpenIdePayload(pos, energy, maxEnergy, statusOrdinal, errorLine,
                hasMonitor, hasDisk, diskLabel, activeFile, diskFiles, diskDirs, consoleLines);
    }

    static void writeStringMap(FriendlyByteBuf buf, Map<String, String> map) {
        buf.writeVarInt(map.size());
        for (Map.Entry<String, String> e : map.entrySet()) {
            buf.writeUtf(e.getKey(), 256);
            buf.writeUtf(e.getValue(), 65536);
        }
    }

    static Map<String, String> readStringMap(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            String k = buf.readUtf(256);
            String v = buf.readUtf(65536);
            map.put(k, v);
        }
        return map;
    }

    static void writeStringList(FriendlyByteBuf buf, List<String> list) {
        buf.writeVarInt(list.size());
        for (String s : list) {
            buf.writeUtf(s, 1024);
        }
    }

    static List<String> readStringList(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        List<String> list = new java.util.ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(buf.readUtf(1024));
        }
        return list;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
