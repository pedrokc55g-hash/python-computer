package com.pythoncomputer.lang;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java JSON validator and pretty-printer for `.json` files in the IDE.
 */
public final class JsonSupport {
    private JsonSupport() {}

    public static List<PyDiagnostics.Diagnostic> validate(String source) {
        if (source == null || source.isBlank()) {
            return List.of();
        }
        String norm = source.replace("\r\n", "\n").replace("\r", "\n");
        Parser p = new Parser(norm);
        try {
            p.parseValue();
            p.skipWs();
            if (!p.isEnd()) {
                p.fail("Caractere inesperado apos o fim do JSON");
            }
            return List.of();
        } catch (JsonSyntaxEx ex) {
            return List.of(new PyDiagnostics.Diagnostic(
                    PyDiagnostics.Severity.ERROR,
                    ex.line,
                    Math.max(0, ex.col - 1),
                    Math.max(1, ex.col + 2),
                    ex.getMessage()
            ));
        }
    }

    /**
     * Returns pretty-printed JSON (4-space indent) if valid, or null if invalid.
     */
    public static String prettyPrint(String source) {
        if (source == null || source.isBlank()) return source;
        if (!validate(source).isEmpty()) return null;

        String norm = source.replace("\r\n", "\n").replace("\r", "\n");
        StringBuilder out = new StringBuilder();
        int indent = 0;
        boolean inStr = false;
        boolean escape = false;

        for (int i = 0; i < norm.length(); i++) {
            char c = norm.charAt(i);
            if (inStr) {
                out.append(c);
                if (escape) {
                    escape = false;
                } else if (c == '\\') {
                    escape = true;
                } else if (c == '"') {
                    inStr = false;
                }
                continue;
            }
            if (Character.isWhitespace(c)) continue;

            switch (c) {
                case '"' -> {
                    inStr = true;
                    out.append(c);
                }
                case '{', '[' -> {
                    char next = nextNonWs(norm, i + 1);
                    if ((c == '{' && next == '}') || (c == '[' && next == ']')) {
                        out.append(c).append(next);
                        i = skipToChar(norm, i + 1, next);
                    } else {
                        out.append(c).append('\n');
                        indent += 4;
                        out.append(" ".repeat(indent));
                    }
                }
                case '}', ']' -> {
                    out.append('\n');
                    indent = Math.max(0, indent - 4);
                    out.append(" ".repeat(indent)).append(c);
                }
                case ',' -> {
                    out.append(",\n").append(" ".repeat(indent));
                }
                case ':' -> out.append(": ");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    private static char nextNonWs(String s, int from) {
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isWhitespace(c)) return c;
        }
        return '\0';
    }

    private static int skipToChar(String s, int from, char target) {
        for (int i = from; i < s.length(); i++) {
            if (s.charAt(i) == target) return i;
        }
        return s.length() - 1;
    }

    private static final class JsonSyntaxEx extends RuntimeException {
        final int line, col;
        JsonSyntaxEx(String msg, int line, int col) {
            super(msg);
            this.line = line;
            this.col = col;
        }
    }

    private static final class Parser {
        final String s;
        int pos = 0, line = 1, col = 1;

        Parser(String s) { this.s = s; }

        boolean isEnd() { return pos >= s.length(); }
        char peek() { return isEnd() ? '\0' : s.charAt(pos); }

        char advance() {
            char c = s.charAt(pos++);
            if (c == '\n') { line++; col = 1; } else { col++; }
            return c;
        }

        void skipWs() {
            while (!isEnd() && Character.isWhitespace(peek())) advance();
        }

        void fail(String msg) {
            throw new JsonSyntaxEx(msg, line, col);
        }

        void parseValue() {
            skipWs();
            if (isEnd()) fail("Fim inesperado do JSON");
            char c = peek();
            switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> expectLiteral("true");
                case 'f' -> expectLiteral("false");
                case 'n' -> expectLiteral("null");
                default -> {
                    if (c == '-' || Character.isDigit(c)) parseNumber();
                    else fail("Valor JSON invalido: '" + c + "'");
                }
            }
        }

        void parseObject() {
            advance(); // '{'
            skipWs();
            if (peek() == '}') { advance(); return; }
            while (true) {
                skipWs();
                if (peek() != '"') fail("Esperada chave string entre aspas duplas");
                parseString();
                skipWs();
                if (peek() != ':') fail("Esperado ':' apos chave do objeto");
                advance();
                parseValue();
                skipWs();
                if (peek() == ',') { advance(); continue; }
                if (peek() == '}') { advance(); return; }
                fail("Esperado ',' ou '}' no objeto JSON");
            }
        }

        void parseArray() {
            advance(); // '['
            skipWs();
            if (peek() == ']') { advance(); return; }
            while (true) {
                parseValue();
                skipWs();
                if (peek() == ',') { advance(); continue; }
                if (peek() == ']') { advance(); return; }
                fail("Esperado ',' ou ']' no array JSON");
            }
        }

        void parseString() {
            int startLine = line, startCol = col;
            advance(); // '"'
            while (!isEnd()) {
                char c = advance();
                if (c == '"') return;
                if (c == '\n') throw new JsonSyntaxEx("String JSON nao fechada", startLine, startCol);
                if (c == '\\') {
                    if (isEnd()) throw new JsonSyntaxEx("Escape incompleto na string", line, col);
                    char esc = advance();
                    if ("\"\\/bfnrtu".indexOf(esc) < 0) {
                        fail("Escape invalido '\\" + esc + "'");
                    }
                    if (esc == 'u') {
                        for (int i = 0; i < 4; i++) {
                            if (isEnd() || !isHex(advance())) fail("Codigo unicode \\uXXXX invalido");
                        }
                    }
                }
            }
            throw new JsonSyntaxEx("String JSON nao fechada", startLine, startCol);
        }

        void parseNumber() {
            if (peek() == '-') advance();
            if (isEnd() || !Character.isDigit(peek())) fail("Numero JSON invalido");
            if (peek() == '0') advance();
            else while (!isEnd() && Character.isDigit(peek())) advance();
            if (peek() == '.') {
                advance();
                if (isEnd() || !Character.isDigit(peek())) fail("Esperado digito apos '.'");
                while (!isEnd() && Character.isDigit(peek())) advance();
            }
            if (peek() == 'e' || peek() == 'E') {
                advance();
                if (peek() == '+' || peek() == '-') advance();
                if (isEnd() || !Character.isDigit(peek())) fail("Expoente invalido no numero");
                while (!isEnd() && Character.isDigit(peek())) advance();
            }
        }

        void expectLiteral(String lit) {
            for (int i = 0; i < lit.length(); i++) {
                if (isEnd() || advance() != lit.charAt(i)) {
                    fail("Esperado '" + lit + "'");
                }
            }
        }

        boolean isHex(char c) {
            return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
        }
    }
}
