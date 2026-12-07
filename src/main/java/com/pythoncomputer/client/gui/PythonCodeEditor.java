package com.pythoncomputer.client.gui;

import com.pythoncomputer.lang.JsonSupport;
import com.pythoncomputer.lang.PyAutocomplete;
import com.pythoncomputer.lang.PyDiagnostics;
import com.pythoncomputer.lang.PyLexer;
import com.pythoncomputer.lang.Token;
import com.pythoncomputer.lang.TokenType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

public class PythonCodeEditor {
    private static final int GUTTER_WIDTH = 30;
    private static final int LINE_HEIGHT = 11;
    private static final int MAX_UNDO = 60;

    // VS Code "Dark+" palette
    private static final int COL_BG = 0xFF1E1E1E;
    private static final int COL_GUTTER_BG = 0xFF1E1E1E;
    private static final int COL_GUTTER_BORDER = 0x00000000;
    private static final int COL_CURRENT_LINE = 0xFF282828;
    private static final int COL_ERROR_LINE = 0x55F14C4C;
    private static final int COL_SELECTION = 0xFF264F78;
    private static final int COL_CURSOR = 0xFFAEAFAD;
    private static final int COL_INDENT_GUIDE = 0xFF404040;
    private static final int COL_LINE_NUM = 0xFF858585;
    private static final int COL_LINE_NUM_ACTIVE = 0xFFC6C6C6;

    private static final int SYN_DEFAULT = 0xFFD4D4D4;
    private static final int SYN_KEYWORD = 0xFF569CD6;
    private static final int SYN_CONTROL = 0xFFC586C0;
    private static final int SYN_BUILTIN_FN = 0xFFDCDCAA;
    private static final int SYN_TYPE = 0xFF4EC9B0;
    private static final int SYN_STRING = 0xFFCE9178;
    private static final int SYN_NUMBER = 0xFFB5CEA8;
    private static final int SYN_COMMENT = 0xFF6A9955;
    private static final int SYN_FUNCTION = 0xFFDCDCAA;
    private static final int SYN_VARIABLE = 0xFF9CDCFE;
    private static final int SYN_OPERATOR = 0xFFD4D4D4;

    private static final Set<String> BUILTIN_FUNCS = Set.of(
            "print", "len", "range", "abs", "round", "min", "max", "sum", "sorted",
            "reversed", "enumerate", "zip", "any", "all", "chr", "ord", "hex", "bin", "open", "type"
    );
    private static final Set<String> BUILTIN_TYPES = Set.of(
            "str", "int", "float", "bool", "list", "tuple", "dict"
    );
    private record UndoState(String text, int cursorLine, int cursorCol) {}

    private int x, y, width, height;
    private final List<String> lines = new ArrayList<>();
    private int cursorLine = 0;
    private int cursorCol = 0;
    private int selAnchorLine = -1;
    private int selAnchorCol = -1;
    private int scrollLine = 0;
    private int scrollX = 0;
    private int errorLine = -1;
    private boolean focused = true;
    private boolean dragging = false;
    private long lastBlinkMs = System.currentTimeMillis();

    public enum FileMode { PYTHON, JSON, TEXT }

    private final Deque<UndoState> undoStack = new ArrayDeque<>();
    private Runnable onModified;
    private java.util.function.Supplier<java.util.Map<String, String>> projectFilesProvider;
    private List<PyDiagnostics.Diagnostic> diagnostics = List.of();
    private FileMode fileMode = FileMode.PYTHON;

    // Autocomplete popup state
    private boolean acOpen = false;
    private PyAutocomplete.Result acResult = null;
    private int acSelected = 0;
    private int acScroll = 0;
    private int acPopupX, acPopupY, acPopupW, acPopupH;

    public PythonCodeEditor(Runnable onModified) {
        this.onModified = onModified;
        lines.add("");
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = Math.max(60, width);
        this.height = Math.max(40, height);
    }

    public void setText(String text) {
        lines.clear();
        String norm = (text == null ? "" : text).replace("\r\n", "\n").replace("\r", "\n");
        String[] split = norm.split("\n", -1);
        for (String s : split) lines.add(s);
        if (lines.isEmpty()) lines.add("");
        cursorLine = 0;
        cursorCol = 0;
        clearSelection();
        scrollLine = 0;
        scrollX = 0;
        undoStack.clear();
        closeAutocomplete();
        recomputeDiagnostics();
    }

    public void setProjectFilesProvider(java.util.function.Supplier<java.util.Map<String, String>> provider) {
        this.projectFilesProvider = provider;
    }

    public List<PyDiagnostics.Diagnostic> getDiagnostics() {
        return diagnostics;
    }

    public void setFileModeForPath(String path) {
        if (path != null && path.endsWith(".json")) {
            this.fileMode = FileMode.JSON;
        } else if (path != null && path.endsWith(".txt")) {
            this.fileMode = FileMode.TEXT;
        } else {
            this.fileMode = FileMode.PYTHON;
        }
        if (this.fileMode != FileMode.PYTHON) {
            closeAutocomplete();
        }
        recomputeDiagnostics();
    }

    public FileMode getFileMode() {
        return fileMode;
    }

    public boolean formatIfJson() {
        if (fileMode != FileMode.JSON) return false;
        String pretty = JsonSupport.prettyPrint(getText());
        if (pretty == null || pretty.equals(getText())) return false;
        pushUndo();
        int oldLine = cursorLine;
        int oldCol = cursorCol;
        lines.clear();
        for (String s : pretty.split("\n", -1)) lines.add(s);
        if (lines.isEmpty()) lines.add("");
        cursorLine = Math.min(oldLine, lines.size() - 1);
        cursorCol = Math.min(oldCol, lines.get(cursorLine).length());
        clearSelection();
        ensureCursorVisible();
        recomputeDiagnostics();
        return true;
    }

    public void recomputeDiagnostics() {
        this.diagnostics = switch (fileMode) {
            case PYTHON -> PyDiagnostics.analyze(getText());
            case JSON -> JsonSupport.validate(getText());
            case TEXT -> List.of();
        };
    }

    public void goToLine(int line1Based) {
        int idx = Math.max(0, Math.min(lines.size() - 1, line1Based - 1));
        cursorLine = idx;
        cursorCol = 0;
        clearSelection();
        ensureCursorVisible();
    }

    public String getText() {
        return String.join("\n", lines);
    }

    public void setErrorLine(int line1Based) {
        this.errorLine = line1Based;
    }

    public void setFocused(boolean focused) {
        this.focused = focused;
        if (!focused) closeAutocomplete();
    }

    public boolean isAutocompleteOpen() {
        return acOpen && acResult != null && !acResult.items().isEmpty();
    }

    public void closeAutocomplete() {
        acOpen = false;
        acResult = null;
        acSelected = 0;
        acScroll = 0;
    }

    public int getCursorLine1Based() {
        return cursorLine + 1;
    }

    public int getCursorCol1Based() {
        return cursorCol + 1;
    }

    // ==================== RENDERING ====================

    public void render(GuiGraphics g, Font font, int mouseX, int mouseY) {
        g.fill(x, y, x + width, y + height, COL_BG);
        g.fill(x, y, x + GUTTER_WIDTH, y + height, COL_GUTTER_BG);
        g.fill(x + GUTTER_WIDTH - 1, y, x + GUTTER_WIDTH, y + height, COL_GUTTER_BORDER);

        int codeX = x + GUTTER_WIDTH + 4;
        int codeW = width - GUTTER_WIDTH - 10;
        int visibleLines = Math.max(1, (height - 4) / LINE_HEIGHT);

        g.enableScissor(x, y, x + width, y + height);

        for (int i = 0; i < visibleLines; i++) {
            int lineIdx = scrollLine + i;
            if (lineIdx >= lines.size()) break;
            int rowY = y + 3 + i * LINE_HEIGHT;
            String lineText = lines.get(lineIdx);

            // Current line or error highlight (runtime or live syntax error)
            boolean hasLiveError = diagnostics.stream()
                    .anyMatch(d -> d.line() == lineIdx + 1 && d.severity() == PyDiagnostics.Severity.ERROR);
            if (errorLine == lineIdx + 1 || hasLiveError) {
                g.fill(x + GUTTER_WIDTH, rowY - 1, x + width - 5, rowY + LINE_HEIGHT - 1, COL_ERROR_LINE);
            } else if (lineIdx == cursorLine && focused) {
                g.fill(x + GUTTER_WIDTH, rowY - 1, x + width - 5, rowY + LINE_HEIGHT - 1, COL_CURRENT_LINE);
            }

            // Line number
            String numStr = Integer.toString(lineIdx + 1);
            int numColor = (errorLine == lineIdx + 1 || hasLiveError) ? 0xFFF48771 : (lineIdx == cursorLine ? COL_LINE_NUM_ACTIVE : COL_LINE_NUM);
            g.drawString(font, numStr, x + GUTTER_WIDTH - 4 - font.width(numStr), rowY + 1, numColor, false);

            // Indentation guides
            int leading = 0;
            while (leading < lineText.length() && lineText.charAt(leading) == ' ') leading++;
            for (int lvl = 4; lvl < leading; lvl += 4) {
                int gx = codeX - scrollX + font.width(" ".repeat(lvl - 4));
                g.fill(gx, rowY - 1, gx + 1, rowY + LINE_HEIGHT - 1, COL_INDENT_GUIDE);
            }

            // Selection highlight on this line
            renderSelectionForLine(g, font, lineIdx, lineText, codeX - scrollX, rowY);

            // Syntax-highlighted code
            renderHighlightedLine(g, font, lineText, codeX - scrollX, rowY + 1);

            // VS Code-style squiggly underlines for errors and warnings
            for (PyDiagnostics.Diagnostic diag : diagnostics) {
                if (diag.line() != lineIdx + 1) continue;
                int sCol = Math.max(0, Math.min(diag.startCol(), lineText.length()));
                int eCol = Math.max(sCol + 1, Math.min(diag.endCol(), Math.max(sCol + 1, lineText.length())));
                int ux0 = codeX - scrollX + font.width(lineText.substring(0, sCol));
                int ux1 = (eCol <= lineText.length())
                        ? codeX - scrollX + font.width(lineText.substring(0, eCol))
                        : ux0 + 6;
                int squiggleCol = diag.severity() == PyDiagnostics.Severity.ERROR ? 0xFFF14C4C : 0xFFCCA700;
                drawSquiggle(g, Math.max(x + GUTTER_WIDTH, ux0), Math.min(x + width - 5, ux1), rowY + LINE_HEIGHT - 2, squiggleCol);
            }

            // Blinking cursor
            if (focused && lineIdx == cursorLine && ((System.currentTimeMillis() - lastBlinkMs) / 500) % 2 == 0) {
                int cx = codeX - scrollX + font.width(lineText.substring(0, Math.min(cursorCol, lineText.length())));
                if (cx >= x + GUTTER_WIDTH) {
                    g.fill(cx, rowY, cx + 1, rowY + LINE_HEIGHT - 1, COL_CURSOR);
                }
            }
        }

        // Vertical scrollbar
        if (lines.size() > visibleLines) {
            int sbX = x + width - 4;
            g.fill(sbX, y, x + width, y + height, 0xFF1E1E1E);
            int thumbH = Math.max(16, (int) ((float) visibleLines / lines.size() * height));
            int maxScroll = Math.max(1, lines.size() - visibleLines);
            int thumbY = y + (int) ((float) scrollLine / maxScroll * (height - thumbH));
            g.fill(sbX, thumbY, x + width, thumbY + thumbH, 0xFF424242);
        }

        g.disableScissor();

        // Render autocomplete popup on top (outside scissor so it never clips awkwardly)
        if (isAutocompleteOpen()) {
            renderAutocompletePopup(g, font, mouseX, mouseY);
        } else {
            renderDiagnosticTooltip(g, font, mouseX, mouseY, codeX, visibleLines);
        }
    }

    private static void drawSquiggle(GuiGraphics g, int x0, int x1, int baseY, int color) {
        if (x1 <= x0) x1 = x0 + 4;
        for (int px = x0; px < x1; px += 2) {
            int dy = ((px - x0) / 2) % 2 == 0 ? 0 : 1;
            g.fill(px, baseY + dy, Math.min(x1, px + 2), baseY + dy + 1, color);
        }
    }

    private void renderDiagnosticTooltip(GuiGraphics g, Font font, int mouseX, int mouseY, int codeX, int visibleLines) {
        if (diagnostics.isEmpty() || mouseX < x + GUTTER_WIDTH || mouseX >= x + width || mouseY < y || mouseY >= y + height) {
            return;
        }
        int lineIdx = scrollLine + (mouseY - (y + 3)) / LINE_HEIGHT;
        if (lineIdx < 0 || lineIdx >= lines.size() || lineIdx >= scrollLine + visibleLines) return;
        String lineText = lines.get(lineIdx);
        for (PyDiagnostics.Diagnostic diag : diagnostics) {
            if (diag.line() != lineIdx + 1) continue;
            int sCol = Math.max(0, Math.min(diag.startCol(), lineText.length()));
            int eCol = Math.max(sCol + 1, Math.min(diag.endCol(), Math.max(sCol + 1, lineText.length())));
            int ux0 = codeX - scrollX + font.width(lineText.substring(0, sCol));
            int ux1 = (eCol <= lineText.length())
                    ? codeX - scrollX + font.width(lineText.substring(0, eCol))
                    : ux0 + 6;
            if (mouseX >= ux0 - 2 && mouseX <= ux1 + 4) {
                String prefix = diag.severity() == PyDiagnostics.Severity.ERROR ? "[ERRO] " : "[AVISO] ";
                String msg = prefix + diag.message();
                int tw = Math.min(260, font.width(msg) + 10);
                int tx = Math.max(x + 4, Math.min(mouseX, x + width - tw - 4));
                int ty = Math.max(y + 2, mouseY - 16);
                int borderCol = diag.severity() == PyDiagnostics.Severity.ERROR ? 0xFFF14C4C : 0xFFCCA700;
                g.fill(tx - 1, ty - 1, tx + tw + 1, ty + 13, borderCol);
                g.fill(tx, ty, tx + tw, ty + 12, 0xFF252526);
                g.drawString(font, font.plainSubstrByWidth(msg, tw - 8), tx + 4, ty + 2, 0xFFE6EDF3, false);
                break;
            }
        }
    }

    private void renderSelectionForLine(GuiGraphics g, Font font, int lineIdx, String lineText, int drawX, int rowY) {
        if (!hasSelection()) return;
        int[] norm = normalizedSelection();
        int sL = norm[0], sC = norm[1], eL = norm[2], eC = norm[3];
        if (lineIdx < sL || lineIdx > eL) return;

        int startCol = (lineIdx == sL) ? Math.min(sC, lineText.length()) : 0;
        int endCol = (lineIdx == eL) ? Math.min(eC, lineText.length()) : lineText.length();
        int x0 = drawX + font.width(lineText.substring(0, startCol));
        int x1 = drawX + font.width(lineText.substring(0, endCol));
        if (lineIdx < eL) x1 += 5;
        if (x1 > x0) {
            g.fill(Math.max(x + GUTTER_WIDTH, x0), rowY - 1, Math.min(x + width - 4, x1), rowY + LINE_HEIGHT - 1, COL_SELECTION);
        }
    }

    private void renderHighlightedLine(GuiGraphics g, Font font, String lineText, int drawX, int drawY) {
        if (lineText.isEmpty()) return;
        if (fileMode == FileMode.TEXT) {
            g.drawString(font, lineText, drawX, drawY, SYN_DEFAULT, false);
            return;
        }
        if (fileMode == FileMode.JSON) {
            renderJsonHighlightedLine(g, font, lineText, drawX, drawY);
            return;
        }
        List<Token> tokens = PyLexer.tokenizeForHighlight(lineText);
        int lastIdx = 0;
        int curX = drawX;

        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            if (t.type() == TokenType.EOF) break;
            int start = Math.max(lastIdx, Math.min(t.startOffset(), lineText.length()));
            int end = Math.max(start, Math.min(t.endOffset(), lineText.length()));

            if (start > lastIdx) {
                String gap = lineText.substring(lastIdx, start);
                g.drawString(font, gap, curX, drawY, SYN_DEFAULT, false);
                curX += font.width(gap);
            }
            if (end > start) {
                String seg = lineText.substring(start, end);
                int color = tokenColor(tokens, i);
                g.drawString(font, seg, curX, drawY, color, false);
                curX += font.width(seg);
            }
            lastIdx = end;
        }
        if (lastIdx < lineText.length()) {
            String tail = lineText.substring(lastIdx);
            g.drawString(font, tail, curX, drawY, SYN_DEFAULT, false);
        }
    }

    private void renderJsonHighlightedLine(GuiGraphics g, Font font, String lineText, int drawX, int drawY) {
        int curX = drawX;
        int i = 0;
        int n = lineText.length();
        while (i < n) {
            char c = lineText.charAt(i);
            if (c == '"') {
                int start = i++;
                boolean esc = false;
                while (i < n) {
                    char ch = lineText.charAt(i++);
                    if (esc) { esc = false; }
                    else if (ch == '\\') { esc = true; }
                    else if (ch == '"') { break; }
                }
                String str = lineText.substring(start, i);
                // Key if followed by ':'
                int look = i;
                while (look < n && lineText.charAt(look) == ' ') look++;
                boolean isKey = look < n && lineText.charAt(look) == ':';
                int col = isKey ? SYN_VARIABLE : SYN_STRING;
                g.drawString(font, str, curX, drawY, col, false);
                curX += font.width(str);
            } else if (Character.isDigit(c) || (c == '-' && i + 1 < n && Character.isDigit(lineText.charAt(i + 1)))) {
                int start = i++;
                while (i < n && (Character.isDigit(lineText.charAt(i)) || lineText.charAt(i) == '.'
                        || lineText.charAt(i) == 'e' || lineText.charAt(i) == 'E'
                        || lineText.charAt(i) == '+' || lineText.charAt(i) == '-')) {
                    i++;
                }
                String num = lineText.substring(start, i);
                g.drawString(font, num, curX, drawY, SYN_NUMBER, false);
                curX += font.width(num);
            } else if (Character.isLetter(c)) {
                int start = i++;
                while (i < n && Character.isLetter(lineText.charAt(i))) i++;
                String word = lineText.substring(start, i);
                int col = (word.equals("true") || word.equals("false") || word.equals("null")) ? SYN_KEYWORD : SYN_DEFAULT;
                g.drawString(font, word, curX, drawY, col, false);
                curX += font.width(word);
            } else {
                String chStr = String.valueOf(c);
                g.drawString(font, chStr, curX, drawY, SYN_DEFAULT, false);
                curX += font.width(chStr);
                i++;
            }
        }
    }

    private int tokenColor(List<Token> tokens, int idx) {
        Token t = tokens.get(idx);
        switch (t.type()) {
            case IF, ELIF, ELSE, FOR, WHILE, RETURN, IMPORT, FROM, AS, TRY, EXCEPT, FINALLY,
                 RAISE, BREAK, CONTINUE, PASS -> {
                return SYN_CONTROL;
            }
            default -> {
            }
        }
        if (t.isKeyword()) return SYN_KEYWORD;
        return switch (t.type()) {
            case STRING, FSTRING -> SYN_STRING;
            case INT, FLOAT -> SYN_NUMBER;
            case COMMENT -> SYN_COMMENT;
            case IDENT -> {
                String lex = t.lexeme();
                TokenType prev = idx > 0 ? tokens.get(idx - 1).type() : null;
                if (prev == TokenType.CLASS) yield SYN_TYPE;
                if (prev == TokenType.DEF) yield SYN_FUNCTION;
                if (prev == TokenType.IMPORT || prev == TokenType.FROM) yield SYN_TYPE;
                if (lex.equals("self")) yield SYN_KEYWORD;
                boolean isCall = idx + 1 < tokens.size() && tokens.get(idx + 1).type() == TokenType.LPAREN;
                if (BUILTIN_TYPES.contains(lex)) yield SYN_TYPE;
                if (BUILTIN_FUNCS.contains(lex) && isCall) yield SYN_BUILTIN_FN;
                if (isCall) {
                    yield Character.isUpperCase(lex.charAt(0)) ? SYN_TYPE : SYN_FUNCTION;
                }
                yield SYN_VARIABLE;
            }
            case PLUS, MINUS, STAR, SLASH, DOUBLE_SLASH, PERCENT, DOUBLE_STAR,
                 EQ, EQ_EQ, BANG_EQ, LT, LT_EQ, GT, GT_EQ,
                 PLUS_EQ, MINUS_EQ, STAR_EQ, SLASH_EQ -> SYN_OPERATOR;
            default -> SYN_DEFAULT;
        };
    }

    private void renderAutocompletePopup(GuiGraphics g, Font font, int mouseX, int mouseY) {
        List<PyAutocomplete.Item> items = acResult.items();
        int maxVisible = Math.min(7, items.size());
        int rowH = 12;
        int descH = 15;
        acPopupW = 230;
        acPopupH = maxVisible * rowH + descH + 4;

        String curLineText = lines.get(cursorLine);
        int cursorScreenX = x + GUTTER_WIDTH + 4 - scrollX + font.width(curLineText.substring(0, Math.min(cursorCol, curLineText.length())));
        int cursorScreenY = y + 3 + (cursorLine - scrollLine) * LINE_HEIGHT;

        acPopupX = Math.max(x + GUTTER_WIDTH, Math.min(cursorScreenX, x + width - acPopupW - 4));
        acPopupY = cursorScreenY + LINE_HEIGHT + 2;
        if (acPopupY + acPopupH > y + height + 50) {
            acPopupY = Math.max(y, cursorScreenY - acPopupH - 2);
        }

        // Shadow & border
        g.fill(acPopupX - 1, acPopupY - 1, acPopupX + acPopupW + 1, acPopupY + acPopupH + 1, 0xFF454545);
        g.fill(acPopupX, acPopupY, acPopupX + acPopupW, acPopupY + acPopupH, 0xFF252526);

        for (int i = 0; i < maxVisible; i++) {
            int idx = acScroll + i;
            if (idx >= items.size()) break;
            PyAutocomplete.Item item = items.get(idx);
            int ry = acPopupY + 2 + i * rowH;

            boolean selected = (idx == acSelected);
            boolean hovered = mouseX >= acPopupX && mouseX < acPopupX + acPopupW && mouseY >= ry && mouseY < ry + rowH;
            if (selected) {
                g.fill(acPopupX + 1, ry, acPopupX + acPopupW - 1, ry + rowH, 0xFF04395E);
            } else if (hovered) {
                g.fill(acPopupX + 1, ry, acPopupX + acPopupW - 1, ry + rowH, 0xFF2A2D2E);
            }

            // Kind badge
            String badge = switch (item.kind()) {
                case METHOD -> "M";
                case FUNCTION -> "F";
                case BUILTIN -> "B";
                case MODULE -> "P";
                case KEYWORD -> "K";
                case VARIABLE -> "V";
                case PROPERTY -> "C";
            };
            int badgeCol = switch (item.kind()) {
                case METHOD, FUNCTION -> 0xFFF2CC60;
                case BUILTIN -> 0xFFD2A8FF;
                case MODULE -> 0xFF56D364;
                case KEYWORD -> 0xFFFF7B72;
                case VARIABLE, PROPERTY -> 0xFF79C0FF;
            };
            g.drawString(font, badge, acPopupX + 4, ry + 2, badgeCol, false);
            g.drawString(font, item.label(), acPopupX + 16, ry + 2, selected ? 0xFFFFFFFF : 0xFFE6EDF3, false);

            // Right-aligned shortened signature
            String sig = item.signature();
            int maxSigW = acPopupW - 22 - font.width(item.label());
            if (maxSigW > 28 && !sig.equals(item.label())) {
                String trimmed = font.plainSubstrByWidth(sig, maxSigW);
                g.drawString(font, trimmed, acPopupX + acPopupW - 4 - font.width(trimmed), ry + 2, 0xFF8B949E, false);
            }
        }

        // Description footer for selected item
        int footerY = acPopupY + maxVisible * rowH + 3;
        g.fill(acPopupX, footerY, acPopupX + acPopupW, acPopupY + acPopupH, 0xFF252526);
        g.fill(acPopupX, footerY, acPopupX + acPopupW, footerY + 1, 0xFF454545);
        if (acSelected >= 0 && acSelected < items.size()) {
            String desc = font.plainSubstrByWidth(items.get(acSelected).description(), acPopupW - 8);
            g.drawString(font, desc, acPopupX + 4, footerY + 4, 0xFFCCCCCC, false);
        }
    }

    // ==================== INPUT HANDLING ====================

    public boolean mouseClicked(double mouseX, double mouseY, int button, Font font) {
        if (button == 0 && isAutocompleteOpen()) {
            if (mouseX >= acPopupX && mouseX <= acPopupX + acPopupW && mouseY >= acPopupY && mouseY <= acPopupY + acPopupH) {
                int relY = (int) mouseY - (acPopupY + 2);
                int clickedIdx = acScroll + relY / 12;
                if (clickedIdx >= 0 && clickedIdx < acResult.items().size()) {
                    acSelected = clickedIdx;
                    acceptAutocomplete();
                }
                return true;
            } else {
                closeAutocomplete();
            }
        }

        if (mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height) {
            focused = true;
            if (button == 0) {
                setCursorFromMouse(mouseX, mouseY, font, false);
                dragging = true;
            }
            return true;
        }
        focused = false;
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, Font font) {
        if (dragging && button == 0) {
            setCursorFromMouse(mouseX, mouseY, font, true);
            return true;
        }
        return false;
    }

    public void mouseReleased() {
        dragging = false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height) {
            int visibleLines = Math.max(1, (height - 4) / LINE_HEIGHT);
            int maxScroll = Math.max(0, lines.size() - visibleLines);
            scrollLine = Math.max(0, Math.min(maxScroll, scrollLine - (int) (scrollY * 3)));
            return true;
        }
        return false;
    }

    private void setCursorFromMouse(double mouseX, double mouseY, Font font, boolean extendSelection) {
        if (extendSelection && !hasSelection()) {
            selAnchorLine = cursorLine;
            selAnchorCol = cursorCol;
        } else if (!extendSelection) {
            clearSelection();
        }
        int row = scrollLine + Math.max(0, (int) ((mouseY - (y + 3)) / LINE_HEIGHT));
        cursorLine = Math.max(0, Math.min(lines.size() - 1, row));
        String lineText = lines.get(cursorLine);
        int relX = (int) mouseX - (x + GUTTER_WIDTH + 4 - scrollX);
        cursorCol = findColForX(lineText, relX, font);
        resetBlink();
    }

    private int findColForX(String line, int targetX, Font font) {
        if (targetX <= 0) return 0;
        int prevW = 0;
        for (int i = 1; i <= line.length(); i++) {
            int w = font.width(line.substring(0, i));
            if (w >= targetX) {
                return (targetX - prevW < w - targetX) ? i - 1 : i;
            }
            prevW = w;
        }
        return line.length();
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!focused) return false;
        boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;

        // Autocomplete navigation
        if (isAutocompleteOpen()) {
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                acSelected = (acSelected + 1) % acResult.items().size();
                ensureAcScroll();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP) {
                acSelected = (acSelected - 1 + acResult.items().size()) % acResult.items().size();
                ensureAcScroll();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_TAB || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                acceptAutocomplete();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closeAutocomplete();
                return true;
            }
        }

        // Ctrl+Space triggers autocomplete manually
        if (ctrl && keyCode == GLFW.GLFW_KEY_SPACE) {
            triggerAutocomplete(true);
            return true;
        }

        if (ctrl) {
            if (keyCode == GLFW.GLFW_KEY_A) {
                selAnchorLine = 0;
                selAnchorCol = 0;
                cursorLine = lines.size() - 1;
                cursorCol = lines.get(cursorLine).length();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_C) {
                if (hasSelection()) {
                    Minecraft.getInstance().keyboardHandler.setClipboard(getSelectedText());
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_X) {
                if (hasSelection()) {
                    Minecraft.getInstance().keyboardHandler.setClipboard(getSelectedText());
                    pushUndo();
                    deleteSelection();
                    notifyModified();
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_V) {
                String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
                if (clip != null && !clip.isEmpty()) {
                    pushUndo();
                    insertText(clip);
                    notifyModified();
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_Z) {
                undo();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_SLASH || keyCode == GLFW.GLFW_KEY_KP_DIVIDE) {
                toggleComment();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_D) {
                duplicateLine();
                return true;
            }
        }

        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> {
                handleMoveKey(shift, () -> {
                    if (cursorCol > 0) cursorCol--;
                    else if (cursorLine > 0) {
                        cursorLine--;
                        cursorCol = lines.get(cursorLine).length();
                    }
                });
                closeAutocomplete();
                return true;
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                handleMoveKey(shift, () -> {
                    if (cursorCol < lines.get(cursorLine).length()) cursorCol++;
                    else if (cursorLine < lines.size() - 1) {
                        cursorLine++;
                        cursorCol = 0;
                    }
                });
                closeAutocomplete();
                return true;
            }
            case GLFW.GLFW_KEY_UP -> {
                handleMoveKey(shift, () -> {
                    if (cursorLine > 0) {
                        cursorLine--;
                        cursorCol = Math.min(cursorCol, lines.get(cursorLine).length());
                    }
                });
                closeAutocomplete();
                return true;
            }
            case GLFW.GLFW_KEY_DOWN -> {
                handleMoveKey(shift, () -> {
                    if (cursorLine < lines.size() - 1) {
                        cursorLine++;
                        cursorCol = Math.min(cursorCol, lines.get(cursorLine).length());
                    }
                });
                closeAutocomplete();
                return true;
            }
            case GLFW.GLFW_KEY_HOME -> {
                handleMoveKey(shift, () -> cursorCol = 0);
                closeAutocomplete();
                return true;
            }
            case GLFW.GLFW_KEY_END -> {
                handleMoveKey(shift, () -> cursorCol = lines.get(cursorLine).length());
                closeAutocomplete();
                return true;
            }
            case GLFW.GLFW_KEY_PAGE_UP -> {
                int step = Math.max(1, (height / LINE_HEIGHT) - 2);
                handleMoveKey(shift, () -> {
                    cursorLine = Math.max(0, cursorLine - step);
                    cursorCol = Math.min(cursorCol, lines.get(cursorLine).length());
                });
                return true;
            }
            case GLFW.GLFW_KEY_PAGE_DOWN -> {
                int step = Math.max(1, (height / LINE_HEIGHT) - 2);
                handleMoveKey(shift, () -> {
                    cursorLine = Math.min(lines.size() - 1, cursorLine + step);
                    cursorCol = Math.min(cursorCol, lines.get(cursorLine).length());
                });
                return true;
            }
            case GLFW.GLFW_KEY_BACKSPACE -> {
                pushUndo();
                if (hasSelection()) {
                    deleteSelection();
                } else if (cursorCol > 0) {
                    String line = lines.get(cursorLine);
                    // Smart 4-space unindent if all spaces before cursor
                    int removeCount = 1;
                    if (cursorCol >= 4 && line.substring(0, cursorCol).chars().allMatch(c -> c == ' ') && cursorCol % 4 == 0) {
                        removeCount = 4;
                    }
                    lines.set(cursorLine, line.substring(0, cursorCol - removeCount) + line.substring(cursorCol));
                    cursorCol -= removeCount;
                } else if (cursorLine > 0) {
                    String prev = lines.get(cursorLine - 1);
                    String curr = lines.remove(cursorLine);
                    cursorLine--;
                    cursorCol = prev.length();
                    lines.set(cursorLine, prev + curr);
                }
                ensureCursorVisible();
                notifyModified();
                if (acOpen) triggerAutocomplete(false);
                return true;
            }
            case GLFW.GLFW_KEY_DELETE -> {
                pushUndo();
                if (hasSelection()) {
                    deleteSelection();
                } else {
                    String line = lines.get(cursorLine);
                    if (cursorCol < line.length()) {
                        lines.set(cursorLine, line.substring(0, cursorCol) + line.substring(cursorCol + 1));
                    } else if (cursorLine < lines.size() - 1) {
                        lines.set(cursorLine, line + lines.remove(cursorLine + 1));
                    }
                }
                notifyModified();
                return true;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                pushUndo();
                if (hasSelection()) deleteSelection();
                String line = lines.get(cursorLine);
                String before = line.substring(0, cursorCol);
                String after = line.substring(cursorCol);

                // Compute auto-indent (and expand {} / [] in JSON/Python)
                int indent = 0;
                while (indent < before.length() && before.charAt(indent) == ' ') indent++;

                String trimBefore = before.trim();
                String trimAfter = after.trim();
                if ((trimBefore.endsWith("{") && trimAfter.startsWith("}"))
                        || (trimBefore.endsWith("[") && trimAfter.startsWith("]"))) {
                    String innerPad = " ".repeat(indent + 4);
                    String outerPad = " ".repeat(indent);
                    lines.set(cursorLine, before);
                    lines.add(cursorLine + 1, innerPad);
                    lines.add(cursorLine + 2, outerPad + after);
                    cursorLine++;
                    cursorCol = innerPad.length();
                    ensureCursorVisible();
                    closeAutocomplete();
                    notifyModified();
                    return true;
                }

                if (fileMode == FileMode.PYTHON && trimBefore.endsWith(":")) {
                    indent += 4;
                }
                String pad = " ".repeat(indent);
                lines.set(cursorLine, before);
                cursorLine++;
                lines.add(cursorLine, pad + after);
                cursorCol = pad.length();
                ensureCursorVisible();
                closeAutocomplete();
                notifyModified();
                return true;
            }
            case GLFW.GLFW_KEY_TAB -> {
                pushUndo();
                if (hasSelection()) deleteSelection();
                insertText("    ");
                notifyModified();
                return true;
            }
        }
        return false;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!focused) return false;
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0) return false;
        if (codePoint < 32 || codePoint == 127) return false;

        pushUndo();
        if (hasSelection()) deleteSelection();

        String line = lines.get(cursorLine);
        // Skip over auto-paired closing characters
        if ((codePoint == ')' || codePoint == ']' || codePoint == '}' || codePoint == '"' || codePoint == '\'')
                && cursorCol < line.length() && line.charAt(cursorCol) == codePoint) {
            cursorCol++;
            resetBlink();
            closeAutocomplete();
            return true;
        }

        // Auto-pairing brackets and quotes
        String pair = switch (codePoint) {
            case '(' -> fileMode == FileMode.TEXT ? null : "()";
            case '[' -> fileMode == FileMode.TEXT ? null : "[]";
            case '{' -> fileMode == FileMode.TEXT ? null : "{}";
            case '"' -> fileMode == FileMode.TEXT ? null : "\"\"";
            case '\'' -> fileMode == FileMode.PYTHON ? "''" : null;
            default -> null;
        };

        if (pair != null) {
            lines.set(cursorLine, line.substring(0, cursorCol) + pair + line.substring(cursorCol));
            cursorCol++;
        } else {
            lines.set(cursorLine, line.substring(0, cursorCol) + codePoint + line.substring(cursorCol));
            cursorCol++;
        }

        ensureCursorVisible();
        notifyModified();

        if (fileMode != FileMode.PYTHON) {
            closeAutocomplete();
            return true;
        }

        // Trigger autocomplete automatically on '.', import clauses, or identifier typing
        if (codePoint == '.') {
            triggerAutocomplete(true);
        } else if (codePoint == ' ' && isImportCompletionContext()) {
            triggerAutocomplete(true);
        } else if (Character.isLetterOrDigit(codePoint) || codePoint == '_') {
            triggerAutocomplete(false);
        } else {
            closeAutocomplete();
        }
        return true;
    }

    private boolean isImportCompletionContext() {
        String before = lines.get(cursorLine).substring(0, Math.min(cursorCol, lines.get(cursorLine).length())).trim();
        return before.equals("from") || before.equals("import")
                || before.matches("^from\\s+[A-Za-z0-9_.]+\\s+import$");
    }

    // ==================== AUTOCOMPLETE HELPERS ====================

    private void triggerAutocomplete(boolean force) {
        if (fileMode != FileMode.PYTHON) {
            closeAutocomplete();
            return;
        }
        String full = getText();
        int offset = getCursorOffset();
        java.util.Map<String, String> proj = projectFilesProvider != null ? projectFilesProvider.get() : java.util.Map.of();
        PyAutocomplete.Result res = PyAutocomplete.complete(full, offset, proj);
        int typedLen = res.replaceEnd() - res.replaceStart();
        boolean afterDot = res.replaceStart() > 0 && full.charAt(res.replaceStart() - 1) == '.';

        if (!res.items().isEmpty() && (force || afterDot || typedLen >= 2)) {
            acResult = res;
            acOpen = true;
            acSelected = 0;
            acScroll = 0;
        } else {
            closeAutocomplete();
        }
    }

    private void acceptAutocomplete() {
        if (!isAutocompleteOpen()) return;
        PyAutocomplete.Item item = acResult.items().get(acSelected);
        pushUndo();
        String full = getText();
        int start = Math.max(0, Math.min(acResult.replaceStart(), full.length()));
        int end = Math.max(start, Math.min(acResult.replaceEnd(), full.length()));
        String updated = full.substring(0, start) + item.insertText() + full.substring(end);
        int newOffset = start + item.cursorOffset();
        setTextPreservingUndo(updated, newOffset);
        closeAutocomplete();
        notifyModified();
    }

    private void toggleComment() {
        pushUndo();
        int from = cursorLine;
        int to = cursorLine;
        if (hasSelection()) {
            int[] n = normalizedSelection();
            from = n[0];
            to = n[2];
        }
        boolean allCommented = true;
        for (int i = from; i <= to; i++) {
            String s = lines.get(i);
            if (!s.isBlank() && !s.stripLeading().startsWith("#")) allCommented = false;
        }
        for (int i = from; i <= to; i++) {
            String s = lines.get(i);
            if (s.isBlank()) continue;
            int ind = s.length() - s.stripLeading().length();
            if (allCommented) {
                String rest = s.substring(ind + 1);
                if (rest.startsWith(" ")) rest = rest.substring(1);
                lines.set(i, s.substring(0, ind) + rest);
            } else {
                lines.set(i, s.substring(0, ind) + "# " + s.substring(ind));
            }
        }
        cursorCol = Math.min(cursorCol, lines.get(cursorLine).length());
        notifyModified();
    }

    private void duplicateLine() {
        pushUndo();
        lines.add(cursorLine + 1, lines.get(cursorLine));
        cursorLine++;
        ensureCursorVisible();
        notifyModified();
    }

    private void ensureAcScroll() {
        int maxVis = 7;
        if (acSelected < acScroll) acScroll = acSelected;
        if (acSelected >= acScroll + maxVis) acScroll = acSelected - maxVis + 1;
    }

    // ==================== EDITING & SELECTION HELPERS ====================

    private int getCursorOffset() {
        int off = 0;
        for (int i = 0; i < cursorLine; i++) {
            off += lines.get(i).length() + 1;
        }
        return off + Math.min(cursorCol, lines.get(cursorLine).length());
    }

    private void setTextPreservingUndo(String text, int targetOffset) {
        lines.clear();
        for (String s : text.split("\n", -1)) lines.add(s);
        if (lines.isEmpty()) lines.add("");
        int rem = Math.max(0, Math.min(targetOffset, text.length()));
        cursorLine = 0;
        cursorCol = 0;
        for (int i = 0; i < lines.size(); i++) {
            int len = lines.get(i).length();
            if (rem <= len) {
                cursorLine = i;
                cursorCol = rem;
                break;
            }
            rem -= (len + 1);
        }
        clearSelection();
        ensureCursorVisible();
    }

    private void insertText(String text) {
        if (hasSelection()) deleteSelection();
        String norm = text.replace("\r\n", "\n").replace("\r", "\n");
        String[] parts = norm.split("\n", -1);
        String line = lines.get(cursorLine);
        String before = line.substring(0, cursorCol);
        String after = line.substring(cursorCol);

        if (parts.length == 1) {
            lines.set(cursorLine, before + parts[0] + after);
            cursorCol += parts[0].length();
        } else {
            lines.set(cursorLine, before + parts[0]);
            for (int i = 1; i < parts.length - 1; i++) {
                lines.add(cursorLine + i, parts[i]);
            }
            cursorLine += parts.length - 1;
            lines.add(cursorLine, parts[parts.length - 1] + after);
            cursorCol = parts[parts.length - 1].length();
        }
        ensureCursorVisible();
    }

    private void handleMoveKey(boolean shift, Runnable moveAction) {
        if (shift && !hasSelection()) {
            selAnchorLine = cursorLine;
            selAnchorCol = cursorCol;
        } else if (!shift) {
            clearSelection();
        }
        moveAction.run();
        ensureCursorVisible();
        resetBlink();
    }

    private boolean hasSelection() {
        return selAnchorLine >= 0 && (selAnchorLine != cursorLine || selAnchorCol != cursorCol);
    }

    private void clearSelection() {
        selAnchorLine = -1;
        selAnchorCol = -1;
    }

    private int[] normalizedSelection() {
        if (selAnchorLine < cursorLine || (selAnchorLine == cursorLine && selAnchorCol <= cursorCol)) {
            return new int[]{selAnchorLine, selAnchorCol, cursorLine, cursorCol};
        }
        return new int[]{cursorLine, cursorCol, selAnchorLine, selAnchorCol};
    }

    private String getSelectedText() {
        if (!hasSelection()) return "";
        int[] n = normalizedSelection();
        if (n[0] == n[2]) {
            return lines.get(n[0]).substring(n[1], n[3]);
        }
        StringBuilder sb = new StringBuilder();
        sb.append(lines.get(n[0]).substring(n[1])).append('\n');
        for (int i = n[0] + 1; i < n[2]; i++) {
            sb.append(lines.get(i)).append('\n');
        }
        sb.append(lines.get(n[2]), 0, n[3]);
        return sb.toString();
    }

    private void deleteSelection() {
        if (!hasSelection()) return;
        int[] n = normalizedSelection();
        String first = lines.get(n[0]).substring(0, n[1]);
        String last = lines.get(n[2]).substring(n[3]);
        for (int i = n[2]; i > n[0]; i--) {
            lines.remove(i);
        }
        lines.set(n[0], first + last);
        cursorLine = n[0];
        cursorCol = n[1];
        clearSelection();
        ensureCursorVisible();
    }

    private void pushUndo() {
        undoStack.push(new UndoState(getText(), cursorLine, cursorCol));
        while (undoStack.size() > MAX_UNDO) {
            undoStack.removeLast();
        }
    }

    private void undo() {
        if (undoStack.isEmpty()) return;
        UndoState st = undoStack.pop();
        lines.clear();
        for (String s : st.text().split("\n", -1)) lines.add(s);
        if (lines.isEmpty()) lines.add("");
        cursorLine = Math.min(st.cursorLine(), lines.size() - 1);
        cursorCol = Math.min(st.cursorCol(), lines.get(cursorLine).length());
        clearSelection();
        ensureCursorVisible();
        closeAutocomplete();
        notifyModified();
    }

    private void ensureCursorVisible() {
        int visibleLines = Math.max(1, (height - 4) / LINE_HEIGHT);
        if (cursorLine < scrollLine) scrollLine = cursorLine;
        if (cursorLine >= scrollLine + visibleLines) scrollLine = cursorLine - visibleLines + 1;
        resetBlink();
    }

    private void resetBlink() {
        lastBlinkMs = System.currentTimeMillis();
    }

    private void notifyModified() {
        recomputeDiagnostics();
        if (onModified != null) onModified.run();
    }
}
