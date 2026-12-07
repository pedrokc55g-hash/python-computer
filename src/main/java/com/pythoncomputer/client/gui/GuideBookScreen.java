package com.pythoncomputer.client.gui;

import com.pythoncomputer.guide.GuideContent;
import com.pythoncomputer.guide.GuideContent.Chapter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/**
 * In-game interactive manual for Python Computer: chapter index on the left,
 * scrollable formatted documentation & recipes on the right.
 */
public class GuideBookScreen extends Screen {
    private static final int C_BG = 0xFF1E1E1E;
    private static final int C_SIDE = 0xFF252526;
    private static final int C_HEADER = 0xFF2D2D2D;
    private static final int C_BORDER = 0xFF3C3C3C;
    private static final int C_ACCENT = 0xFF007ACC;
    private static final int C_CODE_BG = 0xFF15181E;
    private static final int C_GRID_BG = 0xFF262A30;
    private static final int C_FG = 0xFFD4D4D4;
    private static final int C_MUTED = 0xFF969696;
    private static final int C_H1 = 0xFF4EC9B0;
    private static final int C_H2 = 0xFFDCDCAA;
    private static final int C_CODE = 0xFF9CDCFE;

    private enum LineKind { BLANK, H1, H2, TEXT, BULLET, CODE, GRID }
    private record RenderedLine(LineKind kind, FormattedCharSequence seq, String raw) {}

    private final List<Chapter> chapters = GuideContent.chapters();
    private int selectedChapter = 0;
    private int chapterScroll = 0;
    private int contentScroll = 0;
    private final List<RenderedLine> renderedLines = new ArrayList<>();

    private int winX, winY, winW, winH;
    private int sideW;

    public GuideBookScreen() {
        super(Component.literal("Manual - Python Computer"));
    }

    @Override
    protected void init() {
        super.init();
        winW = Math.max(320, (int) (width * 0.80F));
        winH = Math.max(200, (int) (height * 0.82F));
        winX = (width - winW) / 2;
        winY = (height - winH) / 2;
        sideW = Math.min(130, Math.max(96, winW / 4));
        rebuildContentLines();
    }

    private void selectChapter(int idx) {
        if (idx < 0 || idx >= chapters.size()) return;
        selectedChapter = idx;
        contentScroll = 0;
        rebuildContentLines();
    }

    private void rebuildContentLines() {
        renderedLines.clear();
        if (font == null || chapters.isEmpty()) return;
        int maxW = Math.max(80, winW - sideW - 28);
        String body = chapters.get(selectedChapter).body();

        for (String rawLine : body.split("\n", -1)) {
            if (rawLine.isEmpty()) {
                renderedLines.add(new RenderedLine(LineKind.BLANK, FormattedCharSequence.EMPTY, ""));
            } else if (rawLine.startsWith("# ")) {
                String text = rawLine.substring(2);
                for (FormattedCharSequence seq : font.split(Component.literal(text), maxW)) {
                    renderedLines.add(new RenderedLine(LineKind.H1, seq, text));
                }
            } else if (rawLine.startsWith("## ")) {
                String text = rawLine.substring(3);
                for (FormattedCharSequence seq : font.split(Component.literal(text), maxW)) {
                    renderedLines.add(new RenderedLine(LineKind.H2, seq, text));
                }
            } else if (rawLine.startsWith(">")) {
                String code = rawLine.length() > 2 ? rawLine.substring(2) : "";
                renderedLines.add(new RenderedLine(LineKind.CODE, Component.literal(code).getVisualOrderText(), code));
            } else if (rawLine.startsWith("| ")) {
                String grid = rawLine.substring(2);
                renderedLines.add(new RenderedLine(LineKind.GRID, Component.literal(grid).getVisualOrderText(), grid));
            } else if (rawLine.startsWith("- ")) {
                String text = "• " + rawLine.substring(2);
                for (FormattedCharSequence seq : font.split(Component.literal(text), maxW - 4)) {
                    renderedLines.add(new RenderedLine(LineKind.BULLET, seq, text));
                }
            } else {
                for (FormattedCharSequence seq : font.split(Component.literal(rawLine), maxW)) {
                    renderedLines.add(new RenderedLine(LineKind.TEXT, seq, rawLine));
                }
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x99000000);

        // Window frame
        g.fill(winX - 1, winY - 1, winX + winW + 1, winY + winH + 1, C_BORDER);
        g.fill(winX, winY, winX + winW, winY + winH, C_BG);

        // Top header bar
        int headH = 20;
        g.fill(winX, winY, winX + winW, winY + headH, C_HEADER);
        g.fill(winX, winY + headH - 1, winX + winW, winY + headH, C_BORDER);
        g.fill(winX + 6, winY + 5, winX + 9, winY + 10, 0xFF3776AB);
        g.fill(winX + 6, winY + 10, winX + 9, winY + 15, 0xFFFFD43B);
        g.drawString(font, "Manual — Python Computer", winX + 14, winY + 6, 0xFFFFFFFF, false);

        // Close button
        int closeX = winX + winW - 18;
        boolean overClose = mouseX >= closeX && mouseX < winX + winW && mouseY >= winY && mouseY < winY + headH;
        if (overClose) g.fill(closeX, winY, winX + winW, winY + headH - 1, 0xFF9E2A2B);
        g.drawString(font, "×", closeX + 6, winY + 6, 0xFFFFFFFF, false);

        // Left chapter index
        int bodyY = winY + headH;
        int footH = 16;
        int bodyH = winH - headH - footH;
        g.fill(winX, bodyY, winX + sideW, bodyY + bodyH, C_SIDE);
        g.fill(winX + sideW, bodyY, winX + sideW + 1, bodyY + bodyH, C_BORDER);

        int rowH = 14;
        int maxChVis = Math.max(1, (bodyH - 4) / rowH);
        chapterScroll = Math.max(0, Math.min(chapterScroll, Math.max(0, chapters.size() - maxChVis)));

        g.enableScissor(winX, bodyY, winX + sideW, bodyY + bodyH);
        for (int i = 0; i < maxChVis; i++) {
            int idx = chapterScroll + i;
            if (idx >= chapters.size()) break;
            int ry = bodyY + 2 + i * rowH;
            boolean sel = idx == selectedChapter;
            boolean hov = mouseX >= winX && mouseX < winX + sideW && mouseY >= ry && mouseY < ry + rowH;
            if (sel) {
                g.fill(winX, ry, winX + sideW, ry + rowH, 0xFF04395E);
                g.fill(winX, ry, winX + 2, ry + rowH, C_ACCENT);
            } else if (hov) {
                g.fill(winX, ry, winX + sideW, ry + rowH, 0xFF2A2D2E);
            }
            String title = font.plainSubstrByWidth(chapters.get(idx).title(), sideW - 10);
            g.drawString(font, title, winX + 6, ry + 3, sel ? 0xFFFFFFFF : C_FG, false);
        }
        g.disableScissor();

        // Right documentation pane
        int contentX = winX + sideW + 1;
        int contentW = winW - sideW - 1;
        int lineH = 11;
        int maxLinesVis = Math.max(1, (bodyH - 10) / lineH);
        int maxScroll = Math.max(0, renderedLines.size() - maxLinesVis);
        contentScroll = Math.max(0, Math.min(contentScroll, maxScroll));

        g.enableScissor(contentX, bodyY, winX + winW, bodyY + bodyH);
        for (int i = 0; i < maxLinesVis; i++) {
            int idx = contentScroll + i;
            if (idx >= renderedLines.size()) break;
            RenderedLine rl = renderedLines.get(idx);
            int ly = bodyY + 6 + i * lineH;
            int lx = contentX + 10;

            switch (rl.kind()) {
                case BLANK -> {}
                case H1 -> {
                    g.drawString(font, rl.seq(), lx, ly, C_H1, false);
                    g.fill(lx, ly + 9, contentX + contentW - 12, ly + 10, C_BORDER);
                }
                case H2 -> g.drawString(font, rl.seq(), lx, ly + 1, C_H2, false);
                case BULLET -> g.drawString(font, rl.seq(), lx + 2, ly + 1, C_FG, false);
                case TEXT -> g.drawString(font, rl.seq(), lx, ly + 1, C_FG, false);
                case CODE -> {
                    g.fill(lx - 2, ly - 1, contentX + contentW - 12, ly + lineH - 1, C_CODE_BG);
                    g.fill(lx - 2, ly - 1, lx, ly + lineH - 1, C_ACCENT);
                    g.drawString(font, rl.seq(), lx + 4, ly + 1, C_CODE, false);
                }
                case GRID -> {
                    g.fill(lx - 2, ly - 1, contentX + contentW - 12, ly + lineH - 1, C_GRID_BG);
                    g.drawString(font, rl.seq(), lx + 4, ly + 1, 0xFFE6EDF3, false);
                }
            }
        }

        // Scrollbar
        if (renderedLines.size() > maxLinesVis) {
            int sbX = winX + winW - 4;
            g.fill(sbX, bodyY, winX + winW, bodyY + bodyH, 0xFF1A1A1A);
            int thumbH = Math.max(16, (int) ((float) maxLinesVis / renderedLines.size() * bodyH));
            int thumbY = bodyY + (int) ((float) contentScroll / Math.max(1, maxScroll) * (bodyH - thumbH));
            g.fill(sbX, thumbY, winX + winW, thumbY + thumbH, 0xFF424242);
        }
        g.disableScissor();

        // Bottom navigation footer
        int footY = winY + winH - footH;
        g.fill(winX, footY, winX + winW, winY + winH, C_ACCENT);
        String pageInfo = "Capítulo " + (selectedChapter + 1) + "/" + chapters.size() + " — " + chapters.get(selectedChapter).title();
        g.drawString(font, pageInfo, winX + 8, footY + 4, 0xFFFFFFFF, false);
        String navHint = "◀ Anterior   |   Próximo ▶   (Role para ler)";
        g.drawString(font, navHint, winX + winW - font.width(navHint) - 8, footY + 4, 0xFFE6EDF3, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);

        int headH = 20;
        if (mouseX >= winX + winW - 18 && mouseX < winX + winW && mouseY >= winY && mouseY < winY + headH) {
            onClose();
            return true;
        }

        int bodyY = winY + headH;
        int footH = 16;
        int bodyH = winH - headH - footH;

        // Chapter click
        if (mouseX >= winX && mouseX < winX + sideW && mouseY >= bodyY && mouseY < bodyY + bodyH) {
            int idx = chapterScroll + (int) ((mouseY - (bodyY + 2)) / 14);
            if (idx >= 0 && idx < chapters.size()) {
                selectChapter(idx);
                return true;
            }
        }

        // Footer Prev/Next click
        int footY = winY + winH - footH;
        if (mouseY >= footY && mouseY <= winY + winH && mouseX >= winX + winW - 220) {
            if (mouseX < winX + winW - 135) {
                selectChapter(Math.max(0, selectedChapter - 1));
            } else {
                selectChapter(Math.min(chapters.size() - 1, selectedChapter + 1));
            }
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= winX && mouseX < winX + sideW) {
            chapterScroll = Math.max(0, chapterScroll - (int) Math.signum(scrollY) * 2);
            return true;
        }
        contentScroll = Math.max(0, contentScroll - (int) Math.signum(scrollY) * 3);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            selectChapter(Math.max(0, selectedChapter - 1));
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            selectChapter(Math.min(chapters.size() - 1, selectedChapter + 1));
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN) {
            contentScroll += 2;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_UP) {
            contentScroll = Math.max(0, contentScroll - 2);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }
}
