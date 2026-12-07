package com.pythoncomputer.network;

import com.pythoncomputer.PythonComputerMod;
import com.pythoncomputer.blockentity.ComputerBlockEntity.WirelessEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record S2COpenWirelessPayload(BlockPos pos, List<WirelessEntry> connections) implements CustomPacketPayload {
    public static final Type<S2COpenWirelessPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PythonComputerMod.MOD_ID, "open_wireless"));

    public static final StreamCodec<FriendlyByteBuf, S2COpenWirelessPayload> STREAM_CODEC =
            StreamCodec.of(S2COpenWirelessPayload::write, S2COpenWirelessPayload::read);

    private static void write(FriendlyByteBuf buf, S2COpenWirelessPayload p) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.connections.size());
        for (WirelessEntry e : p.connections) {
            buf.writeUtf(e.name(), 64);
            buf.writeVarInt(e.relayId());
            buf.writeBoolean(e.online());
        }
    }

    private static S2COpenWirelessPayload read(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int count = buf.readVarInt();
        List<WirelessEntry> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new WirelessEntry(buf.readUtf(64), buf.readVarInt(), buf.readBoolean()));
        }
        return new S2COpenWirelessPayload(pos, list);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
