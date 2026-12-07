package com.pythoncomputer.client.gui;

import com.pythoncomputer.blockentity.ComputerBlockEntity.WirelessEntry;
import com.pythoncomputer.network.C2SWirelessActionPayload;
import com.pythoncomputer.network.C2SWirelessActionPayload.Action;
import com.pythoncomputer.network.ModNetworking;
import com.pythoncomputer.network.S2COpenWirelessPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Configuration screen for the Computer's built-in Internet/Wireless module.
 */
public class WirelessConfigScreen extends Screen {
    private static final int C_BG = 0xFF1E1E1E;
    private static final int C_CARD = 0xFF252526;
    private static final int C_HEADER = 0xFF2D2D2D;
    private static final int C_BORDER = 0xFF3C3C3C;
    private static final int C_ACCENT = 0xFF007ACC;
    private static final int C_INPUT = 0xFF3C3C3C;
    private static final int C_FG = 0xFFD4D4D4;
    private static final int C_MUTED = 0xFF969696;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final BlockPos pos;
    private List<WirelessEntry> connections;
    private int scroll = 0;

    private boolean adding = false;
    private String idInput = "";
    private String nameInput = "";
    private int activeField = 0;

    private int winX, winY, winW, winH;
    private final List<Hit> hits = new ArrayList<>();

    public WirelessConfigScreen(S2COpenWirelessPayload payload) {
        super(Component.literal("Modulo de Internet"));
        this.pos = payload.pos();
        this.connections = new ArrayList<>(payload.connections());
    }

    public BlockPos getBlockPos() {
        return pos;
    }

    public void applyUpdate(S2COpenWirelessPayload payload) {
        this.connections = new ArrayList<>(payload.connections());
    }

    @Override
    protected void init() {
        super.init();
        winW = Math.min(340, width - 24);
        winH = Math.min(240, height - 24);
        winX = (width - winW) / 2;
        winY = (height - winH) / 2;
    }

    private void submitNewConnection() {
        int id;
        try {
            id = Integer.parseInt(idInput.trim());
        } catch (NumberFormatException e) {
            return;
        }
        String cleanName = nameInput.trim();
        if (id <= 0 || cleanName.isEmpty()) return;

        ModNetworking.sendWirelessAction(new C2SWirelessActionPayload(pos, Action.ADD, cleanName, id));
        adding = false;
        idInput = "";
        nameInput = "";
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        g.fill(0, 0, width, height, 0x88000000);
        g.fill(winX - 1, winY - 1, winX + winW + 1, winY + winH + 1, C_BORDER);
        g.fill(winX, winY, winX + winW, winY + winH, C_BG);

        // Header
        int headH = 22;
        g.fill(winX, winY, winX + winW, winY + headH, C_HEADER);
        g.fill(winX, winY + headH - 1, winX + winW, winY + headH, C_BORDER);
        g.drawString(font, "Modulo de Internet — Relays Wireless", winX + 8, winY + 7, 0xFFFFFFFF, false);

        int addW = 86;
        int addX = winX + winW - addW - 24;
        int addY = winY + 4;
        boolean hovAdd = mouseX >= addX && mouseX < addX + addW && mouseY >= addY && mouseY < addY + 14;
        g.fill(addX, addY, addX + addW, addY + 14, hovAdd ? 0xFF1A8AD4 : C_ACCENT);
        g.drawString(font, "+ Nova Conexao", addX + 6, addY + 3, 0xFFFFFFFF, false);
        hits.add(new Hit(addX, addY, addW, 14, () -> {
            adding = !adding;
            activeField = 0;
        }));

        int closeX = winX + winW - 18;
        boolean hovClose = mouseX >= closeX && mouseX < winX + winW && mouseY >= winY && mouseY < winY + headH;
        if (hovClose) g.fill(closeX, winY, winX + winW, winY + headH - 1, 0xFF9E2A2B);
        g.drawString(font, "×", closeX + 6, winY + 7, 0xFFFFFFFF, false);
        hits.add(new Hit(closeX, winY, 18, headH, this::onClose));

        int curY = winY + headH + 6;

        if (adding) {
            int formH = 62;
            int fx = winX + 8;
            int fw = winW - 16;
            g.fill(fx - 1, curY - 1, fx + fw + 1, curY + formH + 1, C_ACCENT);
            g.fill(fx, curY, fx + fw, curY + formH, C_CARD);

            g.drawString(font, "ID do Relay:", fx + 8, curY + 7, C_FG, false);
            int idX = fx + 82;
            int idW = 64;
            g.fill(idX - 1, curY + 4, idX + idW + 1, curY + 19, activeField == 0 ? C_ACCENT : C_BORDER);
            g.fill(idX, curY + 5, idX + idW, curY + 18, C_INPUT);
            g.drawString(font, idInput + (activeField == 0 ? "_" : ""), idX + 4, curY + 8, 0xFFFFFFFF, false);
            hits.add(new Hit(idX, curY + 4, idW, 15, () -> activeField = 0));

            g.drawString(font, "Nome:", fx + 8, curY + 26, C_FG, false);
            int nmX = fx + 82;
            int nmW = fw - 92;
            g.fill(nmX - 1, curY + 23, nmX + nmW + 1, curY + 38, activeField == 1 ? C_ACCENT : C_BORDER);
            g.fill(nmX, curY + 24, nmX + nmW, curY + 37, C_INPUT);
            g.drawString(font, font.plainSubstrByWidth(nameInput + (activeField == 1 ? "_" : ""), nmW - 8), nmX + 4, curY + 27, 0xFFFFFFFF, false);
            hits.add(new Hit(nmX, curY + 23, nmW, 15, () -> activeField = 1));

            int okW = 64;
            int okX = fx + fw - okW - 64;
            int btnY = curY + 43;
            g.fill(okX, btnY, okX + okW, btnY + 14, 0xFF238636);
            g.drawString(font, "Conectar", okX + 10, btnY + 3, 0xFFFFFFFF, false);
            hits.add(new Hit(okX, btnY, okW, 14, this::submitNewConnection));

            int cancelX = fx + fw - 58;
            g.fill(cancelX, btnY, cancelX + 52, btnY + 14, 0xFF3C3C3C);
            g.drawString(font, "Cancelar", cancelX + 5, btnY + 3, C_FG, false);
            hits.add(new Hit(cancelX, btnY, 52, 14, () -> adding = false));

            curY += formH + 8;
        }

        int footH = 16;
        int listEnd = winY + winH - footH - 4;
        int rowH = 18;
        int maxVis = Math.max(1, (listEnd - curY) / rowH);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, connections.size() - maxVis)));

        if (connections.isEmpty()) {
            g.drawString(font, "Nenhuma conexao configurada.", winX + 12, curY + 8, C_MUTED, false);
            g.drawString(font, "1. Coloque um Relay (Redstone ou Inventory) e clique com botao direito.",
                    winX + 12, curY + 22, C_MUTED, false);
            g.drawString(font, "2. Clique em '+ Nova Conexao' e informe o ID e um nome.",
                    winX + 12, curY + 34, C_MUTED, false);
        }

        for (int i = 0; i < maxVis; i++) {
            int idx = scroll + i;
            if (idx >= connections.size()) break;
            WirelessEntry entry = connections.get(idx);
            int ry = curY + i * rowH;

            g.fill(winX + 8, ry, winX + winW - 8, ry + rowH - 2, C_CARD);
            g.drawString(font, entry.name(), winX + 14, ry + 4, 0xFFFFFFFF, false);

            String idStr = "Relay #" + entry.relayId();
            g.drawString(font, idStr, winX + 140, ry + 4, 0xFF9CDCFE, false);

            String st = entry.online() ? "● ONLINE" : "○ OFFLINE";
            int stCol = entry.online() ? 0xFF56D364 : 0xFFF48771;
            g.drawString(font, st, winX + winW - 82, ry + 4, stCol, false);

            int delX = winX + winW - 24;
            boolean hovDel = mouseX >= delX && mouseX < delX + 14 && mouseY >= ry + 1 && mouseY < ry + 15;
            if (hovDel) g.fill(delX, ry + 1, delX + 14, ry + 15, 0xFF9E2A2B);
            g.drawString(font, "×", delX + 4, ry + 4, 0xFFCCCCCC, false);
            final String remName = entry.name();
            hits.add(new Hit(delX, ry + 1, 14, 14, () ->
                    ModNetworking.sendWirelessAction(new C2SWirelessActionPayload(pos, Action.REMOVE, remName, 0))));
        }

        int footY = winY + winH - footH;
        g.fill(winX, footY, winX + winW, winY + winH, C_ACCENT);
        g.drawString(font, "Conexoes: " + connections.size() + "   |   Modulo de Internet Integrado", winX + 8, footY + 4, 0xFFFFFFFF, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (h.contains(mouseX, mouseY)) {
                    h.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, scroll - (int) Math.signum(scrollY));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (adding) {
                adding = false;
                return true;
            }
            onClose();
            return true;
        }
        if (adding) {
            if (keyCode == GLFW.GLFW_KEY_TAB) {
                activeField = (activeField + 1) % 2;
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                submitNewConnection();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                if (activeField == 0 && !idInput.isEmpty()) idInput = idInput.substring(0, idInput.length() - 1);
                else if (activeField == 1 && !nameInput.isEmpty()) nameInput = nameInput.substring(0, nameInput.length() - 1);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (adding && codePoint >= 32 && codePoint != 127) {
            if (activeField == 0) {
                if (Character.isDigit(codePoint) && idInput.length() < 8) idInput += codePoint;
            } else {
                if (nameInput.length() < 32) nameInput += codePoint;
            }
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }
}
