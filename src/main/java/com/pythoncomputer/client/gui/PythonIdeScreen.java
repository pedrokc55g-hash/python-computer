package com.pythoncomputer.client.gui;

import com.pythoncomputer.block.ComputerBlock;
import com.pythoncomputer.fs.VirtualFileSystem;
import com.pythoncomputer.lang.PyDiagnostics;
import com.pythoncomputer.network.C2SComputerActionPayload;
import com.pythoncomputer.network.C2SComputerActionPayload.Action;
import com.pythoncomputer.network.ModNetworking;
import com.pythoncomputer.network.S2CComputerSyncPayload;
import com.pythoncomputer.network.S2COpenIdePayload;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** In-game IDE that mimics Visual Studio Code (Dark+ theme). All files live on the computer's disk. */
public class PythonIdeScreen extends Screen {
    // Layout
    private static final int ACT_W = 20;
    private static final int TAB_H = 20;
    private static final int CRUMB_H = 13;
    private static final int PANEL_HEADER_H = 15;
    private static final int PANEL_BODY_H = 56;
    private static final int STATUS_H = 14;
    private static final int ROW_H = 12;

    // VS Code Dark+ colors
    private static final int C_ACT_BG = 0xFF333333;
    private static final int C_SIDE_BG = 0xFF252526;
    private static final int C_TAB_INACTIVE = 0xFF2D2D2D;
    private static final int C_EDITOR_BG = 0xFF1E1E1E;
    private static final int C_BORDER = 0xFF3C3C3C;
    private static final int C_FG = 0xFFCCCCCC;
    private static final int C_MUTED = 0xFF969696;
    private static final int C_SEL_FOCUS = 0xFF04395E;
    private static final int C_SEL_IDLE = 0xFF37373D;
    private static final int C_HOVER = 0xFF2A2D2E;
    private static final int C_ACCENT = 0xFF007ACC;
    private static final int C_STATUS_NODISK = 0xFFCA5010;
    private static final int C_INPUT_BG = 0xFF3C3C3C;
    private static final int C_WIDGET_BG = 0xFF252526;

    private record TreeNode(String path, String name, boolean isDir, int depth) {}
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }
    private record ContextEntry(String label, String shortcut, Runnable action) {}

    private enum Overlay { NONE, NEW_FILE, NEW_DIR, RENAME, QUICK_OPEN }
    private enum PanelTab { PROBLEMS, TERMINAL }
    private enum SidebarTab { EXPLORER, SEARCH }

    private record SearchRow(boolean isFolder, String path, int line, String text) {}

    private final BlockPos computerPos;
    private int energy;
    private int maxEnergy;
    private ComputerBlock.Status status;
    private int errorLine;
    private boolean hasMonitor;
    private boolean hasDisk;
    private String diskLabel;

    private VirtualFileSystem diskVfs;
    private final List<String> consoleLines = new ArrayList<>();

    // Editor & tabs
    private final PythonCodeEditor editor;
    private final List<String> openTabs = new ArrayList<>();
    private final Map<String, String> dirtyBuffers = new LinkedHashMap<>();
    private String currentFile = null;
    private String runFile = null;
    private boolean suppressModified = false;

    // Explorer
    private final List<TreeNode> treeNodes = new ArrayList<>();
    private final Set<String> collapsedDirs = new HashSet<>();
    private String selectedPath = "";
    private boolean selectedIsDir = true;
    private boolean treeFocused = false;
    private int treeScroll = 0;

    // Sidebar Search
    private SidebarTab sidebarTab = SidebarTab.EXPLORER;
    private String searchQuery = "";
    private boolean searchFocused = false;
    private int searchScroll = 0;
    private final List<SearchRow> searchResults = new ArrayList<>();

    // Right-click context menu
    private boolean ctxOpen = false;
    private int ctxX, ctxY, ctxW, ctxH;
    private final List<ContextEntry> ctxEntries = new ArrayList<>();

    // Panel
    private PanelTab panelTab = PanelTab.TERMINAL;
    private int consoleScroll = 0;
    private boolean stickBottom = true;

    // Centered 80% window layout
    private int winX, winY, winW, winH;
    private boolean sidebarVisible = true;
    private boolean panelVisible = true;
    private int sideW = 128;
    private int edX, edY, edW, edH, panelY;

    // Overlay (quick input)
    private static final String[] NEW_FILE_EXTS = {".py", ".txt", ".json"};
    private Overlay overlay = Overlay.NONE;
    private String overlayTitle = "";
    private String overlayInput = "";
    private int newFileExtIdx = 0;
    private int quickSel = 0;

    private final List<Hit> hits = new ArrayList<>();
    private int hoverX, hoverY;

    public PythonIdeScreen(S2COpenIdePayload payload) {
        super(Component.literal("Python Computer"));
        this.computerPos = payload.pos();
        this.energy = payload.energy();
        this.maxEnergy = payload.maxEnergy();
        this.status = statusFromOrdinal(payload.statusOrdinal());
        this.errorLine = payload.errorLine();
        this.hasMonitor = payload.hasMonitor();
        this.hasDisk = payload.hasDisk();
        this.diskLabel = payload.diskLabel();
        this.diskVfs = new VirtualFileSystem(payload.diskFiles(), payload.diskDirs());
        this.consoleLines.addAll(payload.consoleLines());

        this.editor = new PythonCodeEditor(this::onEditorModified);
        this.editor.setProjectFilesProvider(this::getAllProjectFiles);
        this.editor.setErrorLine(-1);
        rebuildTree();

        String initial = payload.activeFile();
        if (hasDisk && initial != null && !initial.isEmpty() && diskVfs.readFile(initial) != null) {
            openFileInTab(initial);
        }
        treeFocused = currentFile == null;
    }

    private Map<String, String> getAllProjectFiles() {
        if (!hasDisk) return Map.of();
        Map<String, String> all = new LinkedHashMap<>(diskVfs.getFilesMap());
        all.putAll(dirtyBuffers);
        if (currentFile != null) {
            all.put(currentFile, editor.getText());
        }
        return all;
    }

    public BlockPos getComputerPos() {
        return computerPos;
    }

    public void applySync(S2CComputerSyncPayload sync) {
        this.energy = sync.energy();
        this.maxEnergy = sync.maxEnergy();
        this.status = statusFromOrdinal(sync.statusOrdinal());
        this.errorLine = sync.errorLine();
        this.hasMonitor = sync.hasMonitor();
        this.hasDisk = sync.hasDisk();
        this.diskLabel = sync.diskLabel();

        consoleLines.clear();
        consoleLines.addAll(sync.consoleLines());

        if (sync.filesIncluded()) {
            this.diskVfs = new VirtualFileSystem(sync.diskFiles(), sync.diskDirs());
            if (!hasDisk) {
                openTabs.clear();
                dirtyBuffers.clear();
                currentFile = null;
                suppressModified = true;
                editor.setText("");
                suppressModified = false;
                closeContextMenu();
            } else {
                for (String tab : new ArrayList<>(openTabs)) {
                    if (diskVfs.readFile(tab) == null && !dirtyBuffers.containsKey(tab)) {
                        closeTab(tab);
                    }
                }
                if (currentFile != null && !dirtyBuffers.containsKey(currentFile)) {
                    String latest = diskVfs.readFile(currentFile);
                    if (latest != null && !latest.equals(editor.getText())) {
                        suppressModified = true;
                        editor.setText(latest);
                        suppressModified = false;
                    }
                }
            }
            rebuildTree();
        }
    }

    private ComputerBlock.Status statusFromOrdinal(int ord) {
        ComputerBlock.Status[] vals = ComputerBlock.Status.values();
        return (ord >= 0 && ord < vals.length) ? vals[ord] : ComputerBlock.Status.OFF;
    }

    // ==================== LAYOUT ====================

    @Override
    protected void init() {
        super.init();
        layout();
    }

    private void layout() {
        winW = Math.min(width - 8, Math.max(320, (int) (width * 0.94F)));
        winH = Math.min(height - 8, Math.max(200, (int) (height * 0.94F)));
        winX = (width - winW) / 2;
        winY = (height - winH) / 2;

        sideW = sidebarVisible ? Math.min(156, Math.max(100, winW / 4)) : 0;
        int panelH = panelVisible ? PANEL_HEADER_H + PANEL_BODY_H : 0;
        edX = winX + ACT_W + sideW;
        edY = winY + TAB_H + CRUMB_H;
        edW = winW - ACT_W - sideW;
        edH = winH - TAB_H - CRUMB_H - panelH - STATUS_H;
        panelY = winY + winH - STATUS_H - panelH;
        editor.setBounds(edX, edY, edW, edH);
    }

    // ==================== FILES / TABS ====================

    private void rebuildTree() {
        treeNodes.clear();
        if (!hasDisk) return;
        for (VirtualFileSystem.Entry e : diskVfs.getTreeEntries("", 0)) {
            if (isAnyAncestorCollapsed(e.path())) continue;
            treeNodes.add(new TreeNode(e.path(), e.name(), e.isDir(), e.depth()));
        }
    }

    private boolean isAnyAncestorCollapsed(String fullPath) {
        int idx = fullPath.indexOf('/');
        while (idx >= 0) {
            if (collapsedDirs.contains(fullPath.substring(0, idx))) return true;
            idx = fullPath.indexOf('/', idx + 1);
        }
        return false;
    }

    private void openFileInTab(String path) {
        if (!hasDisk) return;
        if (currentFile != null && dirtyBuffers.containsKey(currentFile)) {
            dirtyBuffers.put(currentFile, editor.getText());
        }
        if (!openTabs.contains(path)) openTabs.add(path);
        currentFile = path;
        selectedPath = path;
        selectedIsDir = false;
        treeFocused = false;

        String content = dirtyBuffers.containsKey(path) ? dirtyBuffers.get(path) : diskVfs.readFile(path);
        suppressModified = true;
        editor.setText(content != null ? content : "");
        editor.setFileModeForPath(path);
        suppressModified = false;
        editor.setFocused(true);
        updateEditorError();
    }

    private void closeTab(String path) {
        int idx = openTabs.indexOf(path);
        openTabs.remove(path);
        dirtyBuffers.remove(path);
        if (path.equals(currentFile)) {
            if (!openTabs.isEmpty()) {
                openFileInTab(openTabs.get(Math.max(0, Math.min(idx, openTabs.size() - 1))));
            } else {
                currentFile = null;
                suppressModified = true;
                editor.setText("");
                suppressModified = false;
            }
        }
    }

    private void onEditorModified() {
        if (suppressModified || currentFile == null) return;
        dirtyBuffers.put(currentFile, editor.getText());
    }

    private void updateEditorError() {
        boolean show = currentFile != null && currentFile.equals(runFile) && status == ComputerBlock.Status.ERROR;
        editor.setErrorLine(show ? errorLine : -1);
    }

    // ==================== CONTEXT MENU ====================

    private void openContextMenu(int mx, int my, TreeNode node) {
        ctxEntries.clear();
        if (!hasDisk) return;
        if (node != null) {
            selectedPath = node.path();
            selectedIsDir = node.isDir();
            treeFocused = true;
            editor.setFocused(false);
            if (node.isDir()) {
                ctxEntries.add(new ContextEntry("Novo Arquivo...", "", () -> openOverlay(Overlay.NEW_FILE)));
                ctxEntries.add(new ContextEntry("Nova Pasta...", "", () -> openOverlay(Overlay.NEW_DIR)));
            }
            ctxEntries.add(new ContextEntry("Renomear", "F2", () -> openOverlay(Overlay.RENAME)));
            ctxEntries.add(new ContextEntry("Excluir", "Del", this::deleteSelected));
        } else {
            selectedPath = "";
            selectedIsDir = true;
            ctxEntries.add(new ContextEntry("Novo Arquivo...", "", () -> openOverlay(Overlay.NEW_FILE)));
            ctxEntries.add(new ContextEntry("Nova Pasta...", "", () -> openOverlay(Overlay.NEW_DIR)));
        }

        ctxW = 112;
        ctxH = ctxEntries.size() * 14 + 4;
        ctxX = Math.max(winX + 2, Math.min(mx, winX + winW - ctxW - 2));
        ctxY = Math.max(winY + 2, Math.min(my, winY + winH - ctxH - 2));
        ctxOpen = true;
    }

    private void closeContextMenu() {
        ctxOpen = false;
        ctxEntries.clear();
    }

    // ==================== ACTIONS ====================

    private void saveCurrentFile() {
        if (currentFile == null || !hasDisk) return;
        if (editor.formatIfJson()) {
            dirtyBuffers.remove(currentFile);
        }
        String text = editor.getText();
        dirtyBuffers.remove(currentFile);
        diskVfs.writeFile(currentFile, text);
        ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.SAVE_FILE, currentFile, text));
    }

    private void runCurrentFile() {
        if (currentFile == null) return;
        saveCurrentFile();
        runFile = currentFile;
        panelVisible = true;
        panelTab = PanelTab.TERMINAL;
        layout();
        ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.RUN_SCRIPT, currentFile, ""));
    }

    private void stopScript() {
        ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.STOP_SCRIPT, "", ""));
    }

    private void clearConsole() {
        consoleLines.clear();
        consoleScroll = 0;
        ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.CLEAR_CONSOLE, "", ""));
    }

    private String selectedFolderPrefix() {
        if (selectedPath.isEmpty()) return "";
        if (selectedIsDir) return selectedPath + "/";
        int slash = selectedPath.lastIndexOf('/');
        return slash >= 0 ? selectedPath.substring(0, slash + 1) : "";
    }

    private void openOverlay(Overlay mode) {
        closeContextMenu();
        if (mode != Overlay.QUICK_OPEN && !hasDisk) return;
        if (mode == Overlay.RENAME && selectedPath.isEmpty()) return;
        overlay = mode;
        editor.setFocused(false);
        quickSel = 0;
        switch (mode) {
            case NEW_FILE -> {
                overlayTitle = "Novo arquivo (Enter confirmar, Tab extensao, Esc cancelar)";
                overlayInput = selectedFolderPrefix();
                newFileExtIdx = 0;
            }
            case NEW_DIR -> {
                overlayTitle = "Nova pasta (Enter confirmar, Esc cancelar)";
                overlayInput = selectedFolderPrefix();
            }
            case RENAME -> {
                overlayTitle = "Renomear (Enter confirmar, Esc cancelar)";
                overlayInput = selectedPath;
            }
            case QUICK_OPEN -> {
                overlayTitle = "";
                overlayInput = "";
            }
            default -> {}
        }
    }

    private void closeOverlay() {
        overlay = Overlay.NONE;
        if (currentFile != null && !treeFocused) editor.setFocused(true);
    }

    private List<String> quickOpenMatches() {
        String q = overlayInput.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String f : diskVfs.getFilesMap().keySet()) {
            if (q.isEmpty() || f.toLowerCase(Locale.ROOT).contains(q)) out.add(f);
            if (out.size() >= 8) break;
        }
        return out;
    }

    private void confirmOverlay() {
        String val = overlayInput.trim().replace('\\', '/');
        while (val.startsWith("/")) val = val.substring(1);
        Overlay mode = overlay;
        if (mode == Overlay.QUICK_OPEN) {
            List<String> m = quickOpenMatches();
            closeOverlay();
            if (!m.isEmpty()) openFileInTab(m.get(Math.min(quickSel, m.size() - 1)));
            return;
        }
        closeOverlay();
        if (val.isEmpty() || !hasDisk) return;
        switch (mode) {
            case NEW_FILE -> {
                String finalPath = val;
                String baseName = val.contains("/") ? val.substring(val.lastIndexOf('/') + 1) : val;
                if (!baseName.contains(".")) {
                    finalPath = val + NEW_FILE_EXTS[newFileExtIdx];
                }
                String initialContent = finalPath.endsWith(".json") ? "{\n    \n}" : "";
                ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.CREATE_FILE, finalPath, ""));
                if (!initialContent.isEmpty()) {
                    ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.SAVE_FILE, finalPath, initialContent));
                }
                diskVfs.writeFile(finalPath, initialContent);
                rebuildTree();
                openFileInTab(finalPath);
            }
            case NEW_DIR -> {
                ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.CREATE_DIR, val, ""));
                diskVfs.mkdir(val);
                rebuildTree();
            }
            case RENAME -> {
                if (!val.equals(selectedPath)) {
                    ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.RENAME_ENTRY, selectedPath, val));
                    int tabIdx = openTabs.indexOf(selectedPath);
                    if (tabIdx >= 0) openTabs.set(tabIdx, val);
                    if (selectedPath.equals(currentFile)) {
                        currentFile = val;
                        editor.setFileModeForPath(val);
                    }
                    if (dirtyBuffers.containsKey(selectedPath)) dirtyBuffers.put(val, dirtyBuffers.remove(selectedPath));
                    diskVfs.rename(selectedPath, val);
                    selectedPath = val;
                    rebuildTree();
                }
            }
            default -> {}
        }
    }

    private void deleteSelected() {
        closeContextMenu();
        if (selectedPath.isEmpty() || !hasDisk) return;
        String target = selectedPath;
        ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.DELETE_ENTRY, target, ""));
        for (String tab : new ArrayList<>(openTabs)) {
            if (tab.equals(target) || tab.startsWith(target + "/")) closeTab(tab);
        }
        diskVfs.delete(target);
        selectedPath = "";
        selectedIsDir = true;
        rebuildTree();
    }

    // ==================== RENDERING ====================

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        hoverX = mouseX;
        hoverY = mouseY;
        updateEditorError();

        // Subtle dimmed backdrop behind 80% window
        g.fill(0, 0, width, height, 0x88000000);
        // Window border & background
        g.fill(winX - 1, winY - 1, winX + winW + 1, winY + winH + 1, C_BORDER);
        g.fill(winX, winY, winX + winW, winY + winH, C_EDITOR_BG);

        renderActivityBar(g);
        if (sidebarVisible) renderSidebar(g);
        renderTabBar(g);
        renderBreadcrumbs(g);
        renderEditorArea(g, mouseX, mouseY);
        if (panelVisible) renderPanel(g);
        renderStatusBar(g);

        if (ctxOpen) renderContextMenu(g, mouseX, mouseY);
        if (overlay != Overlay.NONE) renderOverlay(g);
    }

    private boolean hover(int x, int y, int w, int h) {
        return overlay == Overlay.NONE && !ctxOpen && hoverX >= x && hoverX < x + w && hoverY >= y && hoverY < y + h;
    }

    private void registerHit(int x, int y, int w, int h, Runnable action) {
        hits.add(new Hit(x, y, w, h, action));
    }

    private void renderActivityBar(GuiGraphics g) {
        g.fill(winX, winY, winX + ACT_W, winY + winH - STATUS_H, C_ACT_BG);

        // 1. Explorer icon
        boolean expActive = sidebarVisible && sidebarTab == SidebarTab.EXPLORER;
        int ic = expActive ? 0xFFFFFFFF : 0xFF858585;
        if (expActive) g.fill(winX, winY + 4, winX + 2, winY + 22, 0xFFFFFFFF);
        g.fill(winX + 6, winY + 7, winX + 14, winY + 9, ic);
        g.fill(winX + 6, winY + 7, winX + 8, winY + 18, ic);
        g.fill(winX + 6, winY + 16, winX + 14, winY + 18, ic);
        g.fill(winX + 12, winY + 7, winX + 14, winY + 18, ic);
        g.fill(winX + 10, winY + 11, winX + 16, winY + 13, ic);
        g.fill(winX + 10, winY + 11, winX + 12, winY + 20, ic);
        g.fill(winX + 10, winY + 18, winX + 16, winY + 20, ic);
        g.fill(winX + 14, winY + 11, winX + 16, winY + 20, ic);
        registerHit(winX, winY, ACT_W, 26, () -> toggleSidebarTab(SidebarTab.EXPLORER));

        // 2. Search icon (magnifying glass)
        int sy = winY + 28;
        boolean srActive = sidebarVisible && sidebarTab == SidebarTab.SEARCH;
        int sc = srActive ? 0xFFFFFFFF : 0xFF858585;
        if (srActive) g.fill(winX, sy + 2, winX + 2, sy + 20, 0xFFFFFFFF);
        // Circle ring
        g.fill(winX + 6, sy + 5, winX + 12, sy + 6, sc);
        g.fill(winX + 6, sy + 11, winX + 12, sy + 12, sc);
        g.fill(winX + 5, sy + 6, winX + 6, sy + 11, sc);
        g.fill(winX + 12, sy + 6, winX + 13, sy + 11, sc);
        // Handle
        g.fill(winX + 12, sy + 11, winX + 14, sy + 13, sc);
        g.fill(winX + 13, sy + 12, winX + 15, sy + 14, sc);
        g.fill(winX + 14, sy + 13, winX + 16, sy + 15, sc);
        registerHit(winX, sy, ACT_W, 24, () -> toggleSidebarTab(SidebarTab.SEARCH));
    }

    private void toggleSidebarTab(SidebarTab tab) {
        if (sidebarVisible && sidebarTab == tab) {
            sidebarVisible = false;
            searchFocused = false;
        } else {
            sidebarVisible = true;
            sidebarTab = tab;
            if (tab == SidebarTab.SEARCH) {
                searchFocused = true;
                treeFocused = false;
                editor.setFocused(false);
                rebuildSearchResults();
            } else {
                searchFocused = false;
            }
        }
        layout();
    }

    private void rebuildSearchResults() {
        searchResults.clear();
        if (!hasDisk || searchQuery.isBlank()) return;
        String q = searchQuery.toLowerCase(Locale.ROOT);

        // Matching folders
        for (String dir : diskVfs.getDirsList()) {
            if (dir.toLowerCase(Locale.ROOT).contains(q)) {
                searchResults.add(new SearchRow(true, dir, -1, dir + "/"));
            }
        }

        // Matching file names & line occurrences
        for (Map.Entry<String, String> entry : getAllProjectFiles().entrySet()) {
            String path = entry.getKey();
            String content = entry.getValue();
            boolean nameMatch = path.toLowerCase(Locale.ROOT).contains(q);

            List<SearchRow> lineHits = new ArrayList<>();
            String[] lines = content.replace("\r\n", "\n").split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].toLowerCase(Locale.ROOT).contains(q)) {
                    lineHits.add(new SearchRow(false, path, i + 1, lines[i].trim()));
                }
            }

            if (nameMatch || !lineHits.isEmpty()) {
                String hdr = lineHits.isEmpty() ? path : path + " (" + lineHits.size() + ")";
                searchResults.add(new SearchRow(false, path, -1, hdr));
                searchResults.addAll(lineHits);
            }
        }
    }

    private void renderSidebar(GuiGraphics g) {
        int sx = winX + ACT_W;
        int sy = winY;
        int sh = winH - STATUS_H;
        g.fill(sx, sy, sx + sideW, sy + sh, C_SIDE_BG);

        if (sidebarTab == SidebarTab.SEARCH) {
            renderSearchSidebar(g, sx, sy, sh);
            return;
        }

        g.drawString(font, "EXPLORADOR", sx + 8, sy + 5, C_FG, false);

        if (!hasDisk) {
            g.drawString(font, "NENHUM DISCO", sx + 6, sy + 22, C_FG, false);
            String[] msg = {"Sem armazenamento", "interno.", "", "Insira um Disco", "no Drive ao lado", "para criar e", "editar programas."};
            for (int i = 0; i < msg.length; i++) {
                g.drawString(font, msg[i], sx + 8, sy + 38 + i * 10, C_MUTED, false);
            }
            return;
        }

        // Section header: disk label with +File and +Folder icons only (no R button)
        int hy = sy + 18;
        g.fill(sx, hy, sx + sideW, hy + 14, 0xFF2D2D2D);
        String title = (diskLabel.isBlank() ? "DISCO" : diskLabel).toUpperCase(Locale.ROOT);
        g.drawString(font, "▾", sx + 4, hy + 3, C_FG, false);
        g.drawString(font, font.plainSubstrByWidth(title, sideW - 42), sx + 13, hy + 3, C_FG, false);

        int ix = sx + sideW - 28;
        boolean hf = hover(ix, hy + 1, 12, 12);
        if (hf) g.fill(ix, hy + 1, ix + 12, hy + 13, 0xFF3C3C3C);
        drawFileIcon(g, ix + 3, hy + 3, 0xFFC5C5C5);
        g.fill(ix + 8, hy + 2, ix + 11, hy + 3, 0xFFC5C5C5);
        g.fill(ix + 9, hy + 1, ix + 10, hy + 4, 0xFFC5C5C5);
        registerHit(ix, hy + 1, 12, 12, () -> openOverlay(Overlay.NEW_FILE));

        ix += 14;
        boolean hd = hover(ix, hy + 1, 12, 12);
        if (hd) g.fill(ix, hy + 1, ix + 12, hy + 13, 0xFF3C3C3C);
        drawFolderIcon(g, ix + 2, hy + 4, 0xFFC5C5C5);
        g.fill(ix + 8, hy + 2, ix + 11, hy + 3, 0xFFC5C5C5);
        g.fill(ix + 9, hy + 1, ix + 10, hy + 4, 0xFFC5C5C5);
        registerHit(ix, hy + 1, 12, 12, () -> openOverlay(Overlay.NEW_DIR));

        int listY = hy + 16;
        int listH = sy + sh - listY;
        int maxVis = Math.max(1, listH / ROW_H);
        treeScroll = Math.max(0, Math.min(treeScroll, Math.max(0, treeNodes.size() - maxVis)));

        g.enableScissor(sx, listY, sx + sideW, sy + sh);
        if (treeNodes.isEmpty()) {
            g.drawString(font, "Disco vazio.", sx + 8, listY + 4, C_MUTED, false);
            g.drawString(font, "Use + para criar", sx + 8, listY + 14, C_MUTED, false);
            g.drawString(font, "um arquivo.", sx + 8, listY + 24, C_MUTED, false);
        }
        for (int i = 0; i < maxVis; i++) {
            int idx = treeScroll + i;
            if (idx >= treeNodes.size()) break;
            TreeNode node = treeNodes.get(idx);
            int ry = listY + i * ROW_H;

            boolean selected = node.path().equals(selectedPath);
            if (selected) {
                g.fill(sx, ry, sx + sideW, ry + ROW_H, treeFocused ? C_SEL_FOCUS : C_SEL_IDLE);
            } else if (hover(sx, ry, sideW, ROW_H)) {
                g.fill(sx, ry, sx + sideW, ry + ROW_H, C_HOVER);
            }

            int indent = 6 + node.depth() * 8;
            int tx = sx + indent;
            if (node.isDir()) {
                g.drawString(font, collapsedDirs.contains(node.path()) ? "›" : "⌄", tx, ry + 2, C_FG, false);
                drawFolderIcon(g, tx + 8, ry + 3, 0xFFDCB67A);
            } else {
                drawFileIconForName(g, tx + 7, ry + 2, node.name());
            }
            int nameX = tx + 18;
            String nm = font.plainSubstrByWidth(node.name(), Math.max(10, sx + sideW - nameX - 2));
            g.drawString(font, nm, nameX, ry + 2, selected ? 0xFFFFFFFF : C_FG, false);

            final TreeNode n = node;
            registerHit(sx, ry, sideW, ROW_H, () -> {
                treeFocused = true;
                editor.setFocused(false);
                selectedPath = n.path();
                selectedIsDir = n.isDir();
                if (n.isDir()) {
                    if (!collapsedDirs.remove(n.path())) collapsedDirs.add(n.path());
                    rebuildTree();
                } else {
                    openFileInTab(n.path());
                    treeFocused = true;
                    editor.setFocused(false);
                }
            });
        }
        g.disableScissor();
    }

    private void renderSearchSidebar(GuiGraphics g, int sx, int sy, int sh) {
        g.drawString(font, "PESQUISAR", sx + 8, sy + 5, C_FG, false);

        if (!hasDisk) {
            g.drawString(font, "Sem disco inserido.", sx + 8, sy + 24, C_MUTED, false);
            return;
        }

        // Search input box
        int bx = sx + 6;
        int by = sy + 18;
        int bw = sideW - 12;
        int bh = 15;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, searchFocused ? C_ACCENT : C_BORDER);
        g.fill(bx, by, bx + bw, by + bh, C_INPUT_BG);
        String disp = searchQuery.isEmpty() && !searchFocused
                ? "Pesquisar..."
                : searchQuery + (searchFocused ? "_" : "");
        int dispCol = searchQuery.isEmpty() && !searchFocused ? C_MUTED : 0xFFFFFFFF;
        g.drawString(font, font.plainSubstrByWidth(disp, bw - 16), bx + 4, by + 4, dispCol, false);

        registerHit(bx, by, bw - 12, bh, () -> {
            searchFocused = true;
            treeFocused = false;
            editor.setFocused(false);
        });

        if (!searchQuery.isEmpty()) {
            int cx = bx + bw - 11;
            if (hover(cx, by + 2, 10, 11)) g.fill(cx, by + 2, cx + 10, by + 13, 0xFF4A4A4A);
            g.drawString(font, "×", cx + 2, by + 3, C_FG, false);
            registerHit(cx, by + 2, 10, 11, () -> {
                searchQuery = "";
                searchScroll = 0;
                rebuildSearchResults();
            });
        }

        int listY = by + bh + 5;
        int listH = sy + sh - listY;
        int maxVis = Math.max(1, listH / ROW_H);
        searchScroll = Math.max(0, Math.min(searchScroll, Math.max(0, searchResults.size() - maxVis)));

        g.enableScissor(sx, listY, sx + sideW, sy + sh);
        if (!searchQuery.isBlank() && searchResults.isEmpty()) {
            g.drawString(font, "Nenhum resultado.", sx + 8, listY + 4, C_MUTED, false);
        }
        for (int i = 0; i < maxVis; i++) {
            int idx = searchScroll + i;
            if (idx >= searchResults.size()) break;
            SearchRow row = searchResults.get(idx);
            int ry = listY + i * ROW_H;

            if (hover(sx, ry, sideW, ROW_H)) {
                g.fill(sx, ry, sx + sideW, ry + ROW_H, C_HOVER);
            }

            if (row.isFolder()) {
                drawFolderIcon(g, sx + 8, ry + 3, 0xFFDCB67A);
                g.drawString(font, font.plainSubstrByWidth(row.text(), sideW - 24), sx + 20, ry + 2, 0xFFE6EDF3, false);
                registerHit(sx, ry, sideW, ROW_H, () -> {
                    searchFocused = false;
                    sidebarTab = SidebarTab.EXPLORER;
                    selectedPath = row.path();
                    selectedIsDir = true;
                    collapsedDirs.remove(row.path());
                    rebuildTree();
                });
            } else if (row.line() < 0) {
                // File header
                String shortName = row.path().contains("/") ? row.path().substring(row.path().lastIndexOf('/') + 1) : row.path();
                drawFileIconForName(g, sx + 7, ry + 2, shortName);
                g.drawString(font, font.plainSubstrByWidth(row.text(), sideW - 22), sx + 18, ry + 2, 0xFFFFFFFF, false);
                registerHit(sx, ry, sideW, ROW_H, () -> {
                    searchFocused = false;
                    openFileInTab(row.path());
                });
            } else {
                // Matching line inside file
                String lbl = row.line() + ": " + row.text();
                g.drawString(font, font.plainSubstrByWidth(lbl, sideW - 18), sx + 14, ry + 2, C_MUTED, false);
                registerHit(sx, ry, sideW, ROW_H, () -> {
                    searchFocused = false;
                    openFileInTab(row.path());
                    editor.goToLine(row.line());
                });
            }
        }
        g.disableScissor();
    }

    private void renderContextMenu(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(ctxX - 1, ctxY - 1, ctxX + ctxW + 1, ctxY + ctxH + 1, 0xFF454545);
        g.fill(ctxX, ctxY, ctxX + ctxW, ctxY + ctxH, C_WIDGET_BG);

        for (int i = 0; i < ctxEntries.size(); i++) {
            ContextEntry e = ctxEntries.get(i);
            int ry = ctxY + 2 + i * 14;
            boolean hov = mouseX >= ctxX && mouseX < ctxX + ctxW && mouseY >= ry && mouseY < ry + 14;
            if (hov) {
                g.fill(ctxX + 1, ry, ctxX + ctxW - 1, ry + 14, C_SEL_FOCUS);
            }
            g.drawString(font, e.label(), ctxX + 6, ry + 3, hov ? 0xFFFFFFFF : C_FG, false);
            if (!e.shortcut().isEmpty()) {
                int sw = font.width(e.shortcut());
                g.drawString(font, e.shortcut(), ctxX + ctxW - sw - 6, ry + 3, hov ? 0xFFE6EDF3 : C_MUTED, false);
            }
        }
    }

    private void drawFileIconForName(GuiGraphics g, int x, int y, String fileName) {
        if (fileName != null && fileName.endsWith(".py")) {
            // Python two-snake emblem (8x8)
            int blue = 0xFF3776AB;
            int yellow = 0xFFFFD43B;
            // Blue snake (top/left)
            g.fill(x + 2, y, x + 6, y + 2, blue);
            g.fill(x + 1, y + 2, x + 5, y + 4, blue);
            g.fill(x, y + 3, x + 2, y + 6, blue);
            g.fill(x + 3, y + 1, x + 4, y + 2, 0xFFE6EDF3); // eye
            // Yellow snake (bottom/right)
            g.fill(x + 2, y + 6, x + 6, y + 8, yellow);
            g.fill(x + 3, y + 4, x + 7, y + 6, yellow);
            g.fill(x + 6, y + 2, x + 8, y + 5, yellow);
            g.fill(x + 4, y + 6, x + 5, y + 7, 0xFF1E1E1E); // eye
            return;
        }
        if (fileName != null && fileName.endsWith(".json")) {
            // Orange "{ }" curly braces (8x8)
            int orange = 0xFFF0883E;
            // Left brace '{'
            g.fill(x + 2, y, x + 4, y + 1, orange);
            g.fill(x + 1, y + 1, x + 2, y + 3, orange);
            g.fill(x, y + 3, x + 2, y + 5, orange);
            g.fill(x + 1, y + 5, x + 2, y + 7, orange);
            g.fill(x + 2, y + 7, x + 4, y + 8, orange);
            // Right brace '}'
            g.fill(x + 5, y, x + 7, y + 1, orange);
            g.fill(x + 7, y + 1, x + 8, y + 3, orange);
            g.fill(x + 7, y + 3, x + 9, y + 5, orange);
            g.fill(x + 7, y + 5, x + 8, y + 7, orange);
            g.fill(x + 5, y + 7, x + 7, y + 8, orange);
            return;
        }
        drawFileIcon(g, x + 1, y, 0xFF8B8B8B);
    }

    private void drawFileIcon(GuiGraphics g, int x, int y, int color) {
        g.fill(x, y, x + 6, y + 8, color);
        g.fill(x + 4, y, x + 6, y + 2, C_SIDE_BG);
        g.fill(x + 4, y + 1, x + 5, y + 2, color);
        g.fill(x + 1, y + 3, x + 5, y + 4, 0x66000000);
        g.fill(x + 1, y + 5, x + 5, y + 6, 0x66000000);
    }

    private void drawFolderIcon(GuiGraphics g, int x, int y, int color) {
        g.fill(x, y, x + 4, y + 2, color);
        g.fill(x, y + 1, x + 9, y + 7, color);
    }

    private void renderTabBar(GuiGraphics g) {
        int tx = winX + ACT_W + sideW;
        int ty = winY;
        int rightEdge = winX + winW;
        g.fill(tx, ty, rightEdge, ty + TAB_H, C_SIDE_BG);

        int curX = tx;
        for (String path : new ArrayList<>(openTabs)) {
            boolean active = path.equals(currentFile);
            boolean dirty = dirtyBuffers.containsKey(path);
            String shortName = path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
            int tabW = Math.min(115, font.width(shortName) + 34);
            if (curX + tabW > rightEdge - 40) break;

            boolean hovered = hover(curX, ty, tabW, TAB_H);
            g.fill(curX, ty, curX + tabW, ty + TAB_H, active ? C_EDITOR_BG : C_TAB_INACTIVE);
            if (active) g.fill(curX, ty, curX + tabW, ty + 1, C_ACCENT);
            g.fill(curX + tabW - 1, ty, curX + tabW, ty + TAB_H, C_EDITOR_BG);

            drawFileIconForName(g, curX + 4, ty + 6, shortName);
            g.drawString(font, font.plainSubstrByWidth(shortName, tabW - 32), curX + 14, ty + 6,
                    active ? 0xFFFFFFFF : 0xFF969696, false);

            int cx = curX + tabW - 12;
            boolean overClose = hover(cx - 1, ty + 4, 11, 11);
            if (overClose) g.fill(cx - 1, ty + 4, cx + 10, ty + 15, 0xFF4A4A4A);
            if (dirty && !overClose) {
                g.fill(cx + 2, ty + 8, cx + 6, ty + 12, 0xFFFFFFFF);
            } else if (active || hovered || overClose) {
                g.drawString(font, "×", cx + 1, ty + 5, 0xFFCCCCCC, false);
            }
            final String p = path;
            registerHit(curX, ty, tabW, TAB_H, () -> openFileInTab(p));
            registerHit(cx - 1, ty + 4, 11, 11, () -> closeTab(p));
            curX += tabW;
        }

        // Run / Stop buttons
        int runX = rightEdge - 38;
        if (hover(runX, ty + 2, 16, 16)) g.fill(runX, ty + 2, runX + 16, ty + 18, 0xFF3C3C3C);
        for (int c = 0; c < 6; c++) {
            int h = 10 - c * 2;
            if (h > 0) g.fill(runX + 5 + c, ty + 10 - h / 2, runX + 6 + c, ty + 10 + h / 2, 0xFF89D185);
        }
        registerHit(runX, ty + 2, 16, 16, this::runCurrentFile);

        int stopX = rightEdge - 20;
        if (hover(stopX, ty + 2, 16, 16)) g.fill(stopX, ty + 2, stopX + 16, ty + 18, 0xFF3C3C3C);
        g.fill(stopX + 4, ty + 6, stopX + 12, ty + 14, 0xFFF48771);
        registerHit(stopX, ty + 2, 16, 16, this::stopScript);
    }

    private void renderBreadcrumbs(GuiGraphics g) {
        int bx = winX + ACT_W + sideW;
        int by = winY + TAB_H;
        g.fill(bx, by, winX + winW, by + CRUMB_H, C_EDITOR_BG);
        if (currentFile == null) return;
        String crumb = (diskLabel.isBlank() ? "disco" : diskLabel) + " › " + currentFile.replace("/", " › ");
        g.drawString(font, font.plainSubstrByWidth(crumb, edW - 14), bx + 8, by + 3, 0xFFA9A9A9, false);
    }

    private void renderEditorArea(GuiGraphics g, int mouseX, int mouseY) {
        if (currentFile != null) {
            editor.render(g, font, mouseX, mouseY);
            return;
        }
        g.fill(edX, edY, edX + edW, edY + edH, C_EDITOR_BG);
        int cx = edX + edW / 2;
        int cy = edY + Math.max(8, edH / 2 - 44);

        g.fill(cx - 12, cy, cx - 2, cy + 10, 0xFF3776AB);
        g.fill(cx - 12, cy + 10, cx - 2, cy + 20, 0xFF2B5B84);
        g.fill(cx + 2, cy + 10, cx + 12, cy + 20, 0xFFFFD43B);
        g.fill(cx + 2, cy, cx + 12, cy + 10, 0xFFCFA91F);

        drawCentered(g, "Python Computer", cx, cy + 26, 0xFFCCCCCC);
        if (!hasDisk) {
            drawCentered(g, "Nenhum disco inserido", cx, cy + 40, 0xFFF48771);
            drawCentered(g, "Coloque um Drive com Disco ao lado do PC.", cx, cy + 52, C_MUTED);
            return;
        }
        String[][] keys = {
                {"Abrir arquivo", "Ctrl+P"},
                {"Salvar", "Ctrl+S"},
                {"Executar", "F5"},
                {"Comentar", "Ctrl+/"},
                {"Autocompletar", "Ctrl+Espaco"}
        };
        for (int i = 0; i < keys.length; i++) {
            int ky = cy + 40 + i * 11;
            if (ky + 10 > edY + edH) break;
            g.drawString(font, keys[i][0], cx - 68, ky, C_MUTED, false);
            g.drawString(font, keys[i][1], cx + 68 - font.width(keys[i][1]), ky, 0xFF9CDCFE, false);
        }
    }

    private void drawCentered(GuiGraphics g, String s, int cx, int y, int color) {
        g.drawString(font, s, cx - font.width(s) / 2, y, color, false);
    }

    private void renderPanel(GuiGraphics g) {
        int px = winX + ACT_W + sideW;
        int pw = winW - ACT_W - sideW;
        g.fill(px, panelY, px + pw, panelY + PANEL_HEADER_H + PANEL_BODY_H, C_EDITOR_BG);
        g.fill(px, panelY, px + pw, panelY + 1, C_BORDER);

        List<PyDiagnostics.Diagnostic> liveDiags = currentFile != null ? editor.getDiagnostics() : List.of();
        int errCount = 0;
        int warnCount = 0;
        for (PyDiagnostics.Diagnostic d : liveDiags) {
            if (d.severity() == PyDiagnostics.Severity.ERROR) errCount++;
            else warnCount++;
        }
        for (String l : consoleLines) if (l.startsWith("[ERRO]")) errCount++;
        int problems = errCount + warnCount;

        int tx = px + 8;
        for (PanelTab tab : PanelTab.values()) {
            String label = tab == PanelTab.PROBLEMS ? "PROBLEMAS" + (problems > 0 ? " " + problems : "") : "TERMINAL";
            int w = font.width(label);
            boolean active = tab == panelTab;
            g.drawString(font, label, tx, panelY + 4, active ? 0xFFE7E7E7 : C_MUTED, false);
            if (active) g.fill(tx, panelY + PANEL_HEADER_H - 2, tx + w, panelY + PANEL_HEADER_H - 1, 0xFFE7E7E7);
            final PanelTab t = tab;
            registerHit(tx - 4, panelY, w + 8, PANEL_HEADER_H, () -> panelTab = t);
            tx += w + 14;
        }

        String clear = "Limpar";
        int cw = font.width(clear);
        int clx = px + pw - cw - 20;
        g.drawString(font, clear, clx, panelY + 4, hover(clx, panelY, cw, PANEL_HEADER_H) ? 0xFFFFFFFF : C_MUTED, false);
        registerHit(clx - 2, panelY, cw + 4, PANEL_HEADER_H, this::clearConsole);
        String close = "×";
        int xx = px + pw - 12;
        g.drawString(font, close, xx, panelY + 3, hover(xx - 2, panelY, 12, PANEL_HEADER_H) ? 0xFFFFFFFF : C_MUTED, false);
        registerHit(xx - 2, panelY, 12, PANEL_HEADER_H, () -> {
            panelVisible = false;
            layout();
        });

        List<String> shown = new ArrayList<>();
        List<Integer> problemLines = new ArrayList<>();
        if (panelTab == PanelTab.PROBLEMS) {
            for (PyDiagnostics.Diagnostic d : liveDiags) {
                String tag = d.severity() == PyDiagnostics.Severity.ERROR ? "[ERRO] " : "[AVISO] ";
                shown.add(tag + "Ln " + d.line() + ": " + d.message());
                problemLines.add(d.line());
            }
            for (String l : consoleLines) {
                if (l.startsWith("[ERRO]")) {
                    shown.add(l);
                    problemLines.add(-1);
                }
            }
        } else {
            shown.addAll(consoleLines);
        }

        int bodyY = panelY + PANEL_HEADER_H + 2;
        int lineH = 10;
        int maxVis = Math.max(1, (PANEL_BODY_H - 2) / lineH);
        int maxScroll = Math.max(0, shown.size() - maxVis);
        if (stickBottom) consoleScroll = maxScroll;
        consoleScroll = Math.max(0, Math.min(consoleScroll, maxScroll));
        stickBottom = consoleScroll >= maxScroll;

        g.enableScissor(px, bodyY, px + pw, panelY + PANEL_HEADER_H + PANEL_BODY_H);
        if (shown.isEmpty() && panelTab == PanelTab.PROBLEMS) {
            g.drawString(font, "Nenhum problema.", px + 8, bodyY + 2, C_MUTED, false);
        }
        for (int i = 0; i < maxVis; i++) {
            int idx = consoleScroll + i;
            if (idx >= shown.size()) break;
            String line = shown.get(idx);
            int ly = bodyY + i * lineH;
            int col = 0xFFCCCCCC;
            if (line.startsWith("[ERRO]")) col = 0xFFF48771;
            else if (line.startsWith("[AVISO]")) col = 0xFFCCA700;
            else if (line.startsWith("[ENERGIA]")) col = 0xFFCCA700;
            else if (line.startsWith(">>>")) col = 0xFF3794FF;
            else if (line.startsWith("[INFO]")) col = 0xFF89D185;
            g.drawString(font, font.plainSubstrByWidth(line, pw - 18), px + 8, ly, col, false);

            if (panelTab == PanelTab.PROBLEMS && idx < problemLines.size() && problemLines.get(idx) > 0) {
                final int jumpLine = problemLines.get(idx);
                registerHit(px + 4, ly, pw - 8, lineH, () -> {
                    treeFocused = false;
                    editor.setFocused(true);
                    editor.goToLine(jumpLine);
                });
            }
        }
        g.disableScissor();
    }

    private void renderStatusBar(GuiGraphics g) {
        int sy = winY + winH - STATUS_H;
        g.fill(winX, sy, winX + winW, sy + STATUS_H, hasDisk ? C_ACCENT : C_STATUS_NODISK);

        String stText = switch (status) {
            case RUNNING -> "▶ Rodando";
            case IDLE -> "● Pronto";
            case ERROR -> "✖ Erro";
            case OFF -> "⚠ Sem FE";
        };
        int lx = winX + 6;
        g.drawString(font, stText, lx, sy + 3, 0xFFFFFFFF, false);
        lx += font.width(stText) + 10;
        String disk = hasDisk ? (diskLabel.isBlank() ? "Disco" : diskLabel) : "Sem disco";
        g.drawString(font, font.plainSubstrByWidth(disk, Math.max(30, winW / 5)), lx, sy + 3, 0xFFFFFFFF, false);
        lx += font.width(font.plainSubstrByWidth(disk, Math.max(30, winW / 5))) + 10;

        if (currentFile != null) {
            int eCnt = 0, wCnt = 0;
            for (PyDiagnostics.Diagnostic d : editor.getDiagnostics()) {
                if (d.severity() == PyDiagnostics.Severity.ERROR) eCnt++;
                else wCnt++;
            }
            String diagStr = "✖ " + eCnt + "  ⚠ " + wCnt;
            g.drawString(font, diagStr, lx, sy + 3, 0xFFFFFFFF, false);
            registerHit(lx - 2, sy, font.width(diagStr) + 4, STATUS_H, () -> {
                panelVisible = true;
                panelTab = PanelTab.PROBLEMS;
                layout();
            });
        }

        StringBuilder sb = new StringBuilder();
        if (currentFile != null) {
            String langLabel = switch (editor.getFileMode()) {
                case PYTHON -> "Python";
                case JSON -> "JSON";
                case TEXT -> "Texto";
            };
            sb.append("Ln ").append(editor.getCursorLine1Based()).append(", Col ").append(editor.getCursorCol1Based())
                    .append("   ").append(langLabel).append("   ");
        }
        sb.append("FE ").append(formatFe(energy)).append("/").append(formatFe(maxEnergy));
        sb.append("   MON ").append(hasMonitor ? "✓" : "✗");
        String right = sb.toString();
        g.drawString(font, right, winX + winW - font.width(right) - 6, sy + 3, 0xFFFFFFFF, false);
    }

    private void renderOverlay(GuiGraphics g) {
        int w = Math.min(280, winW - 24);
        int x = winX + (winW - w) / 2;
        int y = winY + 8;

        if (overlay == Overlay.QUICK_OPEN) {
            List<String> matches = quickOpenMatches();
            quickSel = Math.max(0, Math.min(quickSel, Math.max(0, matches.size() - 1)));
            int h = 22 + Math.max(1, matches.size()) * 12 + 4;
            g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF454545);
            g.fill(x, y, x + w, y + h, C_WIDGET_BG);
            g.fill(x + 4, y + 4, x + w - 4, y + 18, C_INPUT_BG);
            g.fill(x + 4, y + 17, x + w - 4, y + 18, C_ACCENT);
            String shown = overlayInput.isEmpty() ? "Digite o nome do arquivo para abrir" : overlayInput;
            g.drawString(font, font.plainSubstrByWidth(shown + (overlayInput.isEmpty() ? "" : "_"), w - 16), x + 8, y + 7,
                    overlayInput.isEmpty() ? 0xFF8C8C8C : 0xFFFFFFFF, false);
            if (matches.isEmpty()) {
                g.drawString(font, hasDisk ? "Nenhum arquivo encontrado" : "Sem disco", x + 8, y + 24, C_MUTED, false);
            }
            for (int i = 0; i < matches.size(); i++) {
                int ry = y + 22 + i * 12;
                if (i == quickSel) g.fill(x + 1, ry, x + w - 1, ry + 12, C_SEL_FOCUS);
                String f = matches.get(i);
                String nm = f.contains("/") ? f.substring(f.lastIndexOf('/') + 1) : f;
                drawFileIconForName(g, x + 5, ry + 1, nm);
                g.drawString(font, nm, x + 18, ry + 2, 0xFFFFFFFF, false);
                if (f.contains("/")) {
                    g.drawString(font, font.plainSubstrByWidth(f.substring(0, f.lastIndexOf('/')), w - 40 - font.width(nm)),
                            x + 22 + font.width(nm), ry + 2, C_MUTED, false);
                }
            }
            return;
        }

        int h = overlay == Overlay.NEW_FILE ? 52 : 36;
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF454545);
        g.fill(x, y, x + w, y + h, C_WIDGET_BG);
        g.fill(x + 4, y + 4, x + w - 4, y + 18, C_INPUT_BG);
        g.fill(x + 4, y + 17, x + w - 4, y + 18, C_ACCENT);
        g.drawString(font, font.plainSubstrByWidth(overlayInput + "_", w - 16), x + 8, y + 7, 0xFFFFFFFF, false);
        g.drawString(font, font.plainSubstrByWidth(overlayTitle, w - 12), x + 8, y + 23, C_MUTED, false);

        if (overlay == Overlay.NEW_FILE) {
            int cx = x + 8;
            int cy = y + 35;
            g.drawString(font, "Tipo:", cx, cy + 2, C_MUTED, false);
            cx += font.width("Tipo:") + 6;
            for (int i = 0; i < NEW_FILE_EXTS.length; i++) {
                String ext = NEW_FILE_EXTS[i];
                int cw = font.width(ext) + 10;
                boolean sel = (i == newFileExtIdx);
                g.fill(cx, cy, cx + cw, cy + 12, sel ? C_ACCENT : 0xFF333333);
                g.drawString(font, ext, cx + 5, cy + 2, sel ? 0xFFFFFFFF : C_FG, false);
                cx += cw + 4;
            }
        }
    }

    private static int fileIconColor(String name) {
        if (name.endsWith(".py")) return 0xFF519ABA;
        if (name.endsWith(".json")) return 0xFFCBCB41;
        return 0xFF8B8B8B;
    }

    // ==================== INPUT ====================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (overlay != Overlay.NONE) {
            if (overlay == Overlay.NEW_FILE && button == 0) {
                int w = Math.min(280, winW - 24);
                int x = winX + (winW - w) / 2;
                int y = winY + 8;
                int cy = y + 35;
                int cx = x + 8 + font.width("Tipo:") + 6;
                for (int i = 0; i < NEW_FILE_EXTS.length; i++) {
                    int cw = font.width(NEW_FILE_EXTS[i]) + 10;
                    if (mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + 12) {
                        newFileExtIdx = i;
                        return true;
                    }
                    cx += cw + 4;
                }
                if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 52) {
                    return true;
                }
            }
            closeOverlay();
            return true;
        }

        // Context menu clicks
        if (ctxOpen) {
            if (button == 0 && mouseX >= ctxX && mouseX < ctxX + ctxW && mouseY >= ctxY && mouseY < ctxY + ctxH) {
                int idx = (int) ((mouseY - (ctxY + 2)) / 14);
                if (idx >= 0 && idx < ctxEntries.size()) {
                    Runnable action = ctxEntries.get(idx).action();
                    closeContextMenu();
                    action.run();
                    return true;
                }
            }
            closeContextMenu();
            if (button == 0) return true;
        }

        // Right-click in Explorer opens VS Code context menu
        if (button == 1 && sidebarVisible && sidebarTab == SidebarTab.EXPLORER && hasDisk) {
            int sx = winX + ACT_W;
            int listY = winY + 34;
            int listEndY = winY + winH - STATUS_H;
            if (mouseX >= sx && mouseX < sx + sideW && mouseY >= listY && mouseY < listEndY) {
                int idx = treeScroll + (int) ((mouseY - listY) / ROW_H);
                TreeNode clicked = (idx >= 0 && idx < treeNodes.size()) ? treeNodes.get(idx) : null;
                openContextMenu((int) mouseX, (int) mouseY, clicked);
                return true;
            }
        }

        if (editor.isAutocompleteOpen() && editor.mouseClicked(mouseX, mouseY, button, font)) {
            return true;
        }
        if (button == 0) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (h.contains(mouseX, mouseY)) {
                    h.action().run();
                    return true;
                }
            }
        }
        if (currentFile != null && editor.mouseClicked(mouseX, mouseY, button, font)) {
            treeFocused = false;
            searchFocused = false;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (overlay == Overlay.NONE && !ctxOpen && currentFile != null && editor.mouseDragged(mouseX, mouseY, button, font)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        editor.mouseReleased();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (overlay != Overlay.NONE || ctxOpen) return true;
        if (sidebarVisible && mouseX >= winX + ACT_W && mouseX < winX + ACT_W + sideW
                && mouseY >= winY && mouseY < winY + winH) {
            if (sidebarTab == SidebarTab.SEARCH) {
                searchScroll = Math.max(0, searchScroll - (int) Math.signum(scrollY) * 2);
            } else {
                treeScroll = Math.max(0, treeScroll - (int) Math.signum(scrollY) * 2);
            }
            return true;
        }
        if (panelVisible && mouseY >= panelY && mouseY < winY + winH - STATUS_H
                && mouseX >= winX + ACT_W + sideW && mouseX < winX + winW) {
            stickBottom = false;
            consoleScroll = Math.max(0, consoleScroll - (int) Math.signum(scrollY) * 2);
            return true;
        }
        if (currentFile != null && editor.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;

        if (ctxOpen && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            closeContextMenu();
            return true;
        }

        if (overlay != Overlay.NONE) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closeOverlay();
            } else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                confirmOverlay();
            } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !overlayInput.isEmpty()) {
                overlayInput = overlayInput.substring(0, overlayInput.length() - 1);
                quickSel = 0;
            } else if (overlay == Overlay.NEW_FILE && keyCode == GLFW.GLFW_KEY_TAB) {
                newFileExtIdx = (newFileExtIdx + 1) % NEW_FILE_EXTS.length;
            } else if (overlay == Overlay.QUICK_OPEN && keyCode == GLFW.GLFW_KEY_DOWN) {
                quickSel++;
            } else if (overlay == Overlay.QUICK_OPEN && keyCode == GLFW.GLFW_KEY_UP) {
                quickSel = Math.max(0, quickSel - 1);
            }
            return true;
        }

        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
        if (ctrl && shift && keyCode == GLFW.GLFW_KEY_F) {
            sidebarVisible = true;
            sidebarTab = SidebarTab.SEARCH;
            searchFocused = true;
            treeFocused = false;
            editor.setFocused(false);
            layout();
            rebuildSearchResults();
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_S) {
            saveCurrentFile();
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_P) {
            openOverlay(Overlay.QUICK_OPEN);
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_B) {
            sidebarVisible = !sidebarVisible;
            layout();
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_J) {
            panelVisible = !panelVisible;
            layout();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_F5) {
            runCurrentFile();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (editor.isAutocompleteOpen()) {
                editor.closeAutocomplete();
                return true;
            }
            onClose();
            return true;
        }

        if (searchFocused && sidebarVisible && sidebarTab == SidebarTab.SEARCH) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !searchQuery.isEmpty()) {
                searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
                searchScroll = 0;
                rebuildSearchResults();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                rebuildSearchResults();
                return true;
            }
        }

        if (treeFocused || currentFile == null) {
            if (keyCode == GLFW.GLFW_KEY_F2) {
                openOverlay(Overlay.RENAME);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_DELETE) {
                deleteSelected();
                return true;
            }
        }

        if (currentFile != null && editor.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        // Consume all non-Escape keys while IDE is open so Minecraft shortcuts (e.g., F2/F5) never leak
        if (keyCode >= GLFW.GLFW_KEY_F1 && keyCode <= GLFW.GLFW_KEY_F12) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (overlay != Overlay.NONE) {
            if (codePoint >= 32 && codePoint != 127 && overlayInput.length() < 100) {
                overlayInput += codePoint;
                quickSel = 0;
            }
            return true;
        }
        if (searchFocused && sidebarVisible && sidebarTab == SidebarTab.SEARCH) {
            if (codePoint >= 32 && codePoint != 127 && searchQuery.length() < 60) {
                searchQuery += codePoint;
                searchScroll = 0;
                rebuildSearchResults();
            }
            return true;
        }
        if (currentFile != null && editor.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        ModNetworking.sendActionToServer(new C2SComputerActionPayload(computerPos, Action.CLOSE_IDE, "", ""));
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    private static String formatFe(int fe) {
        if (fe >= 10_000) return String.format(Locale.ROOT, "%.1fk", fe / 1000.0F);
        return Integer.toString(fe);
    }
}
