package com.pythoncomputer.client.gui;

import com.pythoncomputer.item.MemoryDiskItem;
import com.pythoncomputer.menu.ComputerConfigMenu;
import com.pythoncomputer.network.C2SWirelessActionPayload;
import com.pythoncomputer.network.C2SWirelessActionPayload.Action;
import com.pythoncomputer.network.ModNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Hardware configuration screen opened with Shift + Right-Click on the Computer.
 * Houses the internal Memory Disk slot and the built-in Wireless Internet Module button.
 */
public class ComputerConfigScreen extends AbstractContainerScreen<ComputerConfigMenu> {
    private static final int C_BG = 0xFF1E1E1E;
    private static final int C_CARD = 0xFF252526;
    private static final int C_HEADER = 0xFF2D2D2D;
    private static final int C_BORDER = 0xFF3C3C3C;
    private static final int C_ACCENT = 0xFF007ACC;
    private static final int C_SLOT = 0xFF14181E;

    private int cfgBtnX, cfgBtnY, cfgBtnW, cfgBtnH;

    public ComputerConfigScreen(ComputerConfigMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 176;
        this.imageHeight = 180;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;

        // Outer frame
        g.fill(x - 1, y - 1, x + imageWidth + 1, y + imageHeight + 1, C_BORDER);
        g.fill(x, y, x + imageWidth, y + imageHeight, C_BG);

        // Header
        g.fill(x, y, x + imageWidth, y + 18, C_HEADER);
        g.fill(x, y + 17, x + imageWidth, y + 18, C_BORDER);
        g.drawString(font, "Configuracao do PC", x + 8, y + 5, 0xFFFFFFFF, false);

        // Card 1: Memory Disk slot (left/top)
        g.fill(x + 8, y + 23, x + 86, y + 83, C_CARD);
        g.fill(x + 8, y + 23, x + 86, y + 24, C_BORDER);
        g.drawString(font, "Disco", x + 13, y + 28, 0xFF9CDCFE, false);

        // Highlight slot 0 at (26, 40)
        int sx = x + 25;
        int sy = y + 39;
        g.fill(sx - 1, sy - 1, sx + 19, sy + 19, C_ACCENT);
        g.fill(sx, sy, sx + 18, sy + 18, C_SLOT);

        ItemStack disk = menu.getSlot(0).getItem();
        if (disk.isEmpty()) {
            g.drawString(font, "Vazio", x + 48, y + 45, 0xFF8B949E, false);
        } else {
            String lbl = MemoryDiskItem.getDiskData(disk).label();
            g.drawString(font, font.plainSubstrByWidth(lbl, 34), x + 48, y + 41, 0xFF56D364, false);
            g.drawString(font, "OK", x + 48, y + 51, 0xFF8B949E, false);
        }

        // Card 2: Built-in Internet / Wireless Module (right/top)
        g.fill(x + 90, y + 23, x + 168, y + 83, C_CARD);
        g.fill(x + 90, y + 23, x + 168, y + 24, C_BORDER);
        g.drawString(font, "Internet", x + 96, y + 28, 0xFF39C5CF, false);
        g.drawString(font, "Modulo padrao", x + 96, y + 40, 0xFF8B949E, false);

        cfgBtnX = x + 96;
        cfgBtnY = y + 58;
        cfgBtnW = 66;
        cfgBtnH = 16;
        boolean hov = mouseX >= cfgBtnX && mouseX < cfgBtnX + cfgBtnW && mouseY >= cfgBtnY && mouseY < cfgBtnY + cfgBtnH;
        g.fill(cfgBtnX, cfgBtnY, cfgBtnX + cfgBtnW, cfgBtnY + cfgBtnH, hov ? 0xFF1A8AD4 : C_ACCENT);
        g.drawString(font, "Configurar", cfgBtnX + 8, cfgBtnY + 4, 0xFFFFFFFF, false);

        // Player inventory slots background
        g.drawString(font, "Inventario", x + 8, y + 87, 0xFF969696, false);
        for (int i = 1; i < menu.slots.size(); i++) {
            Slot sl = menu.slots.get(i);
            int px = x + sl.x - 1;
            int py = y + sl.y - 1;
            g.fill(px, py, px + 18, py + 18, C_BORDER);
            g.fill(px + 1, py + 1, px + 17, py + 17, C_SLOT);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // Rendered cleanly in renderBg
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && mouseX >= cfgBtnX && mouseX < cfgBtnX + cfgBtnW
                && mouseY >= cfgBtnY && mouseY < cfgBtnY + cfgBtnH) {
            ModNetworking.sendWirelessAction(new C2SWirelessActionPayload(
                    menu.getComputerPos(), Action.OPEN_SCREEN, "", 0));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
