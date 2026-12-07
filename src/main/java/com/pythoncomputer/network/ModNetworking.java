package com.pythoncomputer.network;

import com.pythoncomputer.blockentity.ComputerBlockEntity;
import com.pythoncomputer.client.ClientPacketHandler;
import com.pythoncomputer.fs.VirtualFileSystem;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetworking {
    private ModNetworking() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToClient(
                S2COpenIdePayload.TYPE,
                S2COpenIdePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPacketHandler.handleOpenIde(payload))
        );

        registrar.playToClient(
                S2CComputerSyncPayload.TYPE,
                S2CComputerSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPacketHandler.handleSync(payload))
        );

        registrar.playToServer(
                C2SComputerActionPayload.TYPE,
                C2SComputerActionPayload.STREAM_CODEC,
                ModNetworking::handleServerAction
        );

        registrar.playToClient(
                S2COpenWirelessPayload.TYPE,
                S2COpenWirelessPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientPacketHandler.handleOpenWireless(payload))
        );

        registrar.playToServer(
                C2SWirelessActionPayload.TYPE,
                C2SWirelessActionPayload.STREAM_CODEC,
                ModNetworking::handleWirelessAction
        );
    }

    public static void sendOpenWireless(ServerPlayer player, ComputerBlockEntity be) {
        PacketDistributor.sendToPlayer(player, new S2COpenWirelessPayload(be.getBlockPos(), be.buildWirelessStatusList()));
    }

    public static void sendWirelessAction(C2SWirelessActionPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    private static void handleWirelessAction(C2SWirelessActionPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            if (player.distanceToSqr(
                    payload.pos().getX() + 0.5,
                    payload.pos().getY() + 0.5,
                    payload.pos().getZ() + 0.5) > 100.0) {
                return;
            }
            if (!(player.level().getBlockEntity(payload.pos()) instanceof ComputerBlockEntity be)) return;
            switch (payload.action()) {
                case OPEN_SCREEN -> {}
                case ADD -> be.addWirelessConnection(payload.name(), payload.relayId());
                case REMOVE -> be.removeWirelessConnection(payload.name());
            }
            sendOpenWireless(player, be);
        });
    }

    public static void sendOpenIde(ServerPlayer player, ComputerBlockEntity be) {
        VirtualFileSystem disk = be.getDiskVfsSnapshot();
        PacketDistributor.sendToPlayer(player, new S2COpenIdePayload(
                be.getBlockPos(),
                be.getEnergyStored(),
                be.getMaxEnergyStored(),
                be.getStatus().ordinal(),
                be.getErrorLine(),
                be.hasMonitor(),
                be.hasDisk(),
                be.getDiskLabel(),
                be.getActiveFile(),
                disk.getFilesMap(),
                disk.getDirsList(),
                be.getConsoleLines()
        ));
    }

    public static void sendComputerSync(ServerPlayer player, ComputerBlockEntity be, boolean includeFiles) {
        VirtualFileSystem disk = includeFiles ? be.getDiskVfsSnapshot() : null;
        PacketDistributor.sendToPlayer(player, new S2CComputerSyncPayload(
                be.getBlockPos(),
                be.getEnergyStored(),
                be.getMaxEnergyStored(),
                be.getStatus().ordinal(),
                be.getErrorLine(),
                be.hasMonitor(),
                be.hasDisk(),
                be.getDiskLabel(),
                be.getConsoleLines(),
                includeFiles,
                includeFiles ? disk.getFilesMap() : Map.of(),
                includeFiles ? disk.getDirsList() : List.of()
        ));
    }

    public static void sendActionToServer(C2SComputerActionPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    private static void handleServerAction(C2SComputerActionPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            if (player.distanceToSqr(
                    payload.pos().getX() + 0.5,
                    payload.pos().getY() + 0.5,
                    payload.pos().getZ() + 0.5) > 100.0) {
                return;
            }
            if (!(player.level().getBlockEntity(payload.pos()) instanceof ComputerBlockEntity be)) return;

            switch (payload.action()) {
                case SAVE_FILE -> be.handleSaveFile(payload.path(), payload.secondary());
                case CREATE_FILE -> be.handleCreateFile(payload.path());
                case CREATE_DIR -> be.handleCreateDir(payload.path());
                case DELETE_ENTRY -> be.handleDeleteEntry(payload.path());
                case RENAME_ENTRY -> be.handleRenameEntry(payload.path(), payload.secondary());
                case RUN_SCRIPT -> be.handleRunScript(payload.path());
                case STOP_SCRIPT -> be.handleStopScript();
                case CLEAR_CONSOLE -> be.handleClearConsole();
                case CLOSE_IDE -> be.closeIdeFor(player);
            }
        });
    }
}
