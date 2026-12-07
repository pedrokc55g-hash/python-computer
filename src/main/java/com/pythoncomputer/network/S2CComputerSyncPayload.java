package com.pythoncomputer.network;

import com.pythoncomputer.PythonComputerMod;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record S2CComputerSyncPayload(
        BlockPos pos,
        int energy,
        int maxEnergy,
        int statusOrdinal,
        int errorLine,
        boolean hasMonitor,
        boolean hasDisk,
        String diskLabel,
        List<String> consoleLines,
        boolean filesIncluded,
        Map<String, String> diskFiles,
        List<String> diskDirs
) implements CustomPacketPayload {

    public static final Type<S2CComputerSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PythonComputerMod.MOD_ID, "computer_sync"));

    public static final StreamCodec<FriendlyByteBuf, S2CComputerSyncPayload> STREAM_CODEC =
            StreamCodec.of(S2CComputerSyncPayload::write, S2CComputerSyncPayload::read);

    private static void write(FriendlyByteBuf buf, S2CComputerSyncPayload p) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.energy);
        buf.writeVarInt(p.maxEnergy);
        buf.writeVarInt(p.statusOrdinal);
        buf.writeVarInt(p.errorLine);
        buf.writeBoolean(p.hasMonitor);
        buf.writeBoolean(p.hasDisk);
        buf.writeUtf(p.diskLabel, 128);
        S2COpenIdePayload.writeStringList(buf, p.consoleLines);
        buf.writeBoolean(p.filesIncluded);
        if (p.filesIncluded) {
            S2COpenIdePayload.writeStringMap(buf, p.diskFiles);
            S2COpenIdePayload.writeStringList(buf, p.diskDirs);
        }
    }

    private static S2CComputerSyncPayload read(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int energy = buf.readVarInt();
        int maxEnergy = buf.readVarInt();
        int statusOrdinal = buf.readVarInt();
        int errorLine = buf.readVarInt();
        boolean hasMonitor = buf.readBoolean();
        boolean hasDisk = buf.readBoolean();
        String diskLabel = buf.readUtf(128);
        List<String> consoleLines = S2COpenIdePayload.readStringList(buf);
        boolean filesIncluded = buf.readBoolean();
        Map<String, String> diskFiles = filesIncluded ? S2COpenIdePayload.readStringMap(buf) : Map.of();
        List<String> diskDirs = filesIncluded ? S2COpenIdePayload.readStringList(buf) : List.of();
        return new S2CComputerSyncPayload(pos, energy, maxEnergy, statusOrdinal, errorLine,
                hasMonitor, hasDisk, diskLabel, consoleLines, filesIncluded, diskFiles, diskDirs);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
