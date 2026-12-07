package com.pythoncomputer.network;

import com.pythoncomputer.PythonComputerMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record C2SComputerActionPayload(
        BlockPos pos,
        Action action,
        String path,
        String secondary
) implements CustomPacketPayload {

    public enum Action {
        SAVE_FILE,
        CREATE_FILE,
        CREATE_DIR,
        DELETE_ENTRY,
        RENAME_ENTRY,
        RUN_SCRIPT,
        STOP_SCRIPT,
        CLEAR_CONSOLE,
        CLOSE_IDE
    }

    public static final Type<C2SComputerActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PythonComputerMod.MOD_ID, "computer_action"));

    public static final StreamCodec<FriendlyByteBuf, C2SComputerActionPayload> STREAM_CODEC =
            StreamCodec.of(C2SComputerActionPayload::write, C2SComputerActionPayload::read);

    private static void write(FriendlyByteBuf buf, C2SComputerActionPayload p) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.action);
        buf.writeUtf(p.path == null ? "" : p.path, 512);
        buf.writeUtf(p.secondary == null ? "" : p.secondary, 65536);
    }

    private static C2SComputerActionPayload read(FriendlyByteBuf buf) {
        return new C2SComputerActionPayload(
                buf.readBlockPos(),
                buf.readEnum(Action.class),
                buf.readUtf(512),
                buf.readUtf(65536)
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
