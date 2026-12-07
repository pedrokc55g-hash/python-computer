package com.pythoncomputer.client;

import com.pythoncomputer.client.gui.GuideBookScreen;
import com.pythoncomputer.client.gui.PythonIdeScreen;
import com.pythoncomputer.client.gui.WirelessConfigScreen;
import com.pythoncomputer.network.S2CComputerSyncPayload;
import com.pythoncomputer.network.S2COpenIdePayload;
import com.pythoncomputer.network.S2COpenWirelessPayload;
import net.minecraft.client.Minecraft;

public final class ClientPacketHandler {
    private ClientPacketHandler() {}

    public static void handleOpenIde(S2COpenIdePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new PythonIdeScreen(payload));
    }

    public static void handleSync(S2CComputerSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PythonIdeScreen screen && screen.getComputerPos().equals(payload.pos())) {
            screen.applySync(payload);
        }
    }

    public static void openGuideBook() {
        Minecraft.getInstance().setScreen(new GuideBookScreen());
    }

    public static void handleOpenWireless(S2COpenWirelessPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof WirelessConfigScreen screen && screen.getBlockPos().equals(payload.pos())) {
            screen.applyUpdate(payload);
        } else {
            mc.setScreen(new WirelessConfigScreen(payload));
        }
    }
}
