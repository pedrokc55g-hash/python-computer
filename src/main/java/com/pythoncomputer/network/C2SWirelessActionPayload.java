package com.pythoncomputer.network;

import com.pythoncomputer.PythonComputerMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record C2SWirelessActionPayload(BlockPos pos, Action action, String name, int relayId) implements CustomPacketPayload {
    public enum Action { OPEN_SCREEN, ADD, REMOVE }

    public static final Type<C2SWirelessActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PythonComputerMod.MOD_ID, "wireless_action"));

    public static final StreamCodec<FriendlyByteBuf, C2SWirelessActionPayload> STREAM_CODEC =
            StreamCodec.of(C2SWirelessActionPayload::write, C2SWirelessActionPayload::read);

    private static void write(FriendlyByteBuf buf, C2SWirelessActionPayload p) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.action);
        buf.writeUtf(p.name == null ? "" : p.name, 64);
        buf.writeVarInt(p.relayId);
    }

    private static C2SWirelessActionPayload read(FriendlyByteBuf buf) {
        return new C2SWirelessActionPayload(
                buf.readBlockPos(),
                buf.readEnum(Action.class),
                buf.readUtf(64),
                buf.readVarInt()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
