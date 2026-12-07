package com.pythoncomputer.lang;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PyLexer {
    private static final Map<String, TokenType> KEYWORDS = new HashMap<>();

    static {
        KEYWORDS.put("def", TokenType.DEF);
        KEYWORDS.put("class", TokenType.CLASS);
        KEYWORDS.put("if", TokenType.IF);
        KEYWORDS.put("elif", TokenType.ELIF);
        KEYWORDS.put("else", TokenType.ELSE);
        KEYWORDS.put("while", TokenType.WHILE);
        KEYWORDS.put("for", TokenType.FOR);
        KEYWORDS.put("in", TokenType.IN);
        KEYWORDS.put("break", TokenType.BREAK);
        KEYWORDS.put("continue", TokenType.CONTINUE);
        KEYWORDS.put("pass", TokenType.PASS);
        KEYWORDS.put("return", TokenType.RETURN);
        KEYWORDS.put("import", TokenType.IMPORT);
        KEYWORDS.put("from", TokenType.FROM);
        KEYWORDS.put("as", TokenType.AS);
        KEYWORDS.put("and", TokenType.AND);
        KEYWORDS.put("or", TokenType.OR);
        KEYWORDS.put("not", TokenType.NOT);
        KEYWORDS.put("is", TokenType.IS);
        KEYWORDS.put("True", TokenType.TRUE);
        KEYWORDS.put("False", TokenType.FALSE);
        KEYWORDS.put("None", TokenType.NONE);
        KEYWORDS.put("try", TokenType.TRY);
        KEYWORDS.put("except", TokenType.EXCEPT);
        KEYWORDS.put("finally", TokenType.FINALLY);
        KEYWORDS.put("raise", TokenType.RAISE);
        KEYWORDS.put("global", TokenType.GLOBAL);
        KEYWORDS.put("lambda", TokenType.LAMBDA);
        KEYWORDS.put("del", TokenType.DEL);
    }

    private final String source;
    private final boolean lenient;
    private final List<Token> tokens = new ArrayList<>();
    private final Deque<Integer> indentStack = new ArrayDeque<>();

    private int pos = 0;
    private int line = 1;
    private int col = 1;
    private int parenDepth = 0;
    private boolean atLineStart = true;

    private PyLexer(String source, boolean lenient) {
        this.source = source.replace("\r\n", "\n").replace("\r", "\n");
        this.lenient = lenient;
        this.indentStack.push(0);
    }

    public static List<Token> tokenize(String source) {
        return new PyLexer(source, false).scanAll();
    }

    public static List<Token> tokenizeForHighlight(String source) {
        return new PyLexer(source, true).scanAll();
    }

    private List<Token> scanAll() {
        while (!isAtEnd()) {
            if (atLineStart && parenDepth == 0) {
                handleIndentation();
                if (isAtEnd()) {
                    break;
                }
                if (atLineStart) {
                    // Blank/comment-only line consumed: re-evaluate indentation on next line
                    continue;
                }
            }

            char c = peek();

            if (c == ' ' || c == '\t') {
                advance();
                continue;
            }

            if (c == '\\' && peekNext() == '\n') {
                advance();
                advance();
                continue;
            }

            if (c == '#') {
                int start = pos;
                int startCol = col;
                while (!isAtEnd() && peek() != '\n') {
                    advance();
                }
                if (lenient) {
                    tokens.add(new Token(TokenType.COMMENT, source.substring(start, pos), null, line, startCol, start, pos));
                }
                continue;
            }

            if (c == '\n') {
                int start = pos;
                int startCol = col;
                int startLine = line;
                advance();
                if (parenDepth == 0) {
                    if (!tokens.isEmpty()) {
                        TokenType last = tokens.get(tokens.size() - 1).type();
                        if (last != TokenType.NEWLINE && last != TokenType.INDENT && last != TokenType.DEDENT) {
                            tokens.add(new Token(TokenType.NEWLINE, "\n", null, startLine, startCol, start, pos));
                        }
                    }
                    atLineStart = true;
                }
                continue;
            }

            atLineStart = false;

            // f-string
            if ((c == 'f' || c == 'F') && (peekNext() == '"' || peekNext() == '\'')) {
                scanString(true);
                continue;
            }

            // normal string
            if (c == '"' || c == '\'') {
                scanString(false);
                continue;
            }

            // number
            if (Character.isDigit(c) || (c == '.' && Character.isDigit(peekNext()))) {
                scanNumber();
                continue;
            }

            // identifier / keyword
            if (isIdentStart(c)) {
                scanIdentifier();
                continue;
            }

            scanOperatorOrDelimiter();
        }

        if (!lenient) {
            if (!tokens.isEmpty()) {
                TokenType last = tokens.get(tokens.size() - 1).type();
                if (last != TokenType.NEWLINE && last != TokenType.DEDENT) {
                    tokens.add(new Token(TokenType.NEWLINE, "\n", null, line, col, pos, pos));
                }
            }
            while (indentStack.size() > 1) {
                indentStack.pop();
                tokens.add(new Token(TokenType.DEDENT, "", null, line, col, pos, pos));
            }
        }
        tokens.add(new Token(TokenType.EOF, "", null, line, col, pos, pos));
        return tokens;
    }

    private void handleIndentation() {
        int startPos = pos;
        int indent = 0;
        while (!isAtEnd()) {
            char c = peek();
            if (c == ' ') {
                indent++;
                advance();
            } else if (c == '\t') {
                indent += 4;
                advance();
            } else {
                break;
            }
        }

        if (isAtEnd()) {
            return;
        }

        // Blank line or comment-only line
        if (peek() == '\n') {
            advance();
            return;
        }
        if (peek() == '#') {
            int commentStart = pos;
            int commentCol = col;
            while (!isAtEnd() && peek() != '\n') {
                advance();
            }
            if (lenient) {
                tokens.add(new Token(TokenType.COMMENT, source.substring(commentStart, pos), null, line, commentCol, commentStart, pos));
            }
            if (!isAtEnd() && peek() == '\n') {
                advance();
            }
            return;
        }

        atLineStart = false;
        if (lenient) {
            return;
        }

        int currentIndent = indentStack.peek();
        if (indent > currentIndent) {
            indentStack.push(indent);
            tokens.add(new Token(TokenType.INDENT, "", null, line, 1, startPos, pos));
        } else if (indent < currentIndent) {
            while (indentStack.size() > 1 && indentStack.peek() > indent) {
                indentStack.pop();
                tokens.add(new Token(TokenType.DEDENT, "", null, line, 1, startPos, pos));
            }
            if (indentStack.peek() != indent) {
                throw new PyError("IndentationError", "Indentacao invalida na linha " + line, line);
            }
        }
    }

    private void scanString(boolean isFString) {
        int start = pos;
        int startLine = line;
        int startCol = col;
        if (isFString) {
            advance(); // skip 'f'/'F'
        }
        char quote = advance();
        boolean triple = false;
        if (peek() == quote && peekNext() == quote) {
            triple = true;
            advance();
            advance();
        }

        StringBuilder sb = new StringBuilder();
        while (!isAtEnd()) {
            char c = peek();
            if (triple) {
                if (c == quote && peekNext() == quote && peekAt(2) == quote) {
                    advance();
                    advance();
                    advance();
                    tokens.add(new Token(isFString ? TokenType.FSTRING : TokenType.STRING,
                            source.substring(start, pos), sb.toString(), startLine, startCol, start, pos));
                    return;
                }
            } else {
                if (c == quote) {
                    advance();
                    tokens.add(new Token(isFString ? TokenType.FSTRING : TokenType.STRING,
                            source.substring(start, pos), sb.toString(), startLine, startCol, start, pos));
                    return;
                }
                if (c == '\n') {
                    if (lenient) {
                        tokens.add(new Token(isFString ? TokenType.FSTRING : TokenType.STRING,
                                source.substring(start, pos), sb.toString(), startLine, startCol, start, pos));
                        return;
                    }
                    throw new PyError("SyntaxError", "String nao fechada antes da quebra de linha", startLine);
                }
            }

            if (c == '\\') {
                advance();
                if (isAtEnd()) break;
                char esc = advance();
                switch (esc) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'r' -> sb.append('\r');
                    case '\\' -> sb.append('\\');
                    case '"' -> sb.append('"');
                    case '\'' -> sb.append('\'');
                    case '0' -> sb.append('\0');
                    default -> {
                        sb.append('\\');
                        sb.append(esc);
                    }
                }
            } else {
                sb.append(advance());
            }
        }

        if (lenient) {
            tokens.add(new Token(isFString ? TokenType.FSTRING : TokenType.STRING,
                    source.substring(start, pos), sb.toString(), startLine, startCol, start, pos));
            return;
        }
        throw new PyError("SyntaxError", "String nao terminada", startLine);
    }

    private void scanNumber() {
        int start = pos;
        int startLine = line;
        int startCol = col;

        // Hex or binary literal
        if (peek() == '0' && (peekNext() == 'x' || peekNext() == 'X')) {
            advance();
            advance();
            while (!isAtEnd() && (isHexDigit(peek()) || peek() == '_')) {
                advance();
            }
            String lex = source.substring(start, pos);
            String clean = lex.substring(2).replace("_", "");
            if (clean.isEmpty()) {
                if (lenient) {
                    tokens.add(new Token(TokenType.INT, lex, 0L, startLine, startCol, start, pos));
                    return;
                }
                throw new PyError("SyntaxError", "Numero hexadecimal invalido: " + lex, startLine);
            }
            tokens.add(new Token(TokenType.INT, lex, Long.parseLong(clean, 16), startLine, startCol, start, pos));
            return;
        }

        if (peek() == '0' && (peekNext() == 'b' || peekNext() == 'B')) {
            advance();
            advance();
            while (!isAtEnd() && (peek() == '0' || peek() == '1' || peek() == '_')) {
                advance();
            }
            String lex = source.substring(start, pos);
            String clean = lex.substring(2).replace("_", "");
            if (clean.isEmpty()) {
                if (lenient) {
                    tokens.add(new Token(TokenType.INT, lex, 0L, startLine, startCol, start, pos));
                    return;
                }
                throw new PyError("SyntaxError", "Numero binario invalido: " + lex, startLine);
            }
            tokens.add(new Token(TokenType.INT, lex, Long.parseLong(clean, 2), startLine, startCol, start, pos));
            return;
        }

        boolean isFloat = false;
        while (!isAtEnd() && (Character.isDigit(peek()) || peek() == '_')) {
            advance();
        }
        if (peek() == '.' && (Character.isDigit(peekNext()) || pos > start)) {
            // Avoid consuming dot if followed by identifier (e.g., 1.foo)
            if (Character.isDigit(peekNext())) {
                isFloat = true;
                advance();
                while (!isAtEnd() && (Character.isDigit(peek()) || peek() == '_')) {
                    advance();
                }
            }
        }
        if (peek() == 'e' || peek() == 'E') {
            isFloat = true;
            advance();
            if (peek() == '+' || peek() == '-') {
                advance();
            }
            while (!isAtEnd() && (Character.isDigit(peek()) || peek() == '_')) {
                advance();
            }
        }

        String lex = source.substring(start, pos);
        String clean = lex.replace("_", "");
        try {
            if (isFloat) {
                tokens.add(new Token(TokenType.FLOAT, lex, Double.parseDouble(clean), startLine, startCol, start, pos));
            } else {
                tokens.add(new Token(TokenType.INT, lex, Long.parseLong(clean), startLine, startCol, start, pos));
            }
        } catch (NumberFormatException e) {
            if (lenient) {
                tokens.add(new Token(TokenType.INT, lex, 0L, startLine, startCol, start, pos));
            } else {
                throw new PyError("SyntaxError", "Numero invalido: " + lex, startLine);
            }
        }
    }

    private void scanIdentifier() {
        int start = pos;
        int startLine = line;
        int startCol = col;
        while (!isAtEnd() && isIdentPart(peek())) {
            advance();
        }
        String lex = source.substring(start, pos);
        TokenType type = KEYWORDS.getOrDefault(lex, TokenType.IDENT);
        Object literal = switch (type) {
            case TRUE -> Boolean.TRUE;
            case FALSE -> Boolean.FALSE;
            default -> null;
        };
        tokens.add(new Token(type, lex, literal, startLine, startCol, start, pos));
    }

    private void scanOperatorOrDelimiter() {
        int start = pos;
        int startLine = line;
        int startCol = col;
        char c = advance();

        TokenType type = switch (c) {
            case '(' -> {
                parenDepth++;
                yield TokenType.LPAREN;
            }
            case ')' -> {
                parenDepth = Math.max(0, parenDepth - 1);
                yield TokenType.RPAREN;
            }
            case '[' -> {
                parenDepth++;
                yield TokenType.LBRACKET;
            }
            case ']' -> {
                parenDepth = Math.max(0, parenDepth - 1);
                yield TokenType.RBRACKET;
            }
            case '{' -> {
                parenDepth++;
                yield TokenType.LBRACE;
            }
            case '}' -> {
                parenDepth = Math.max(0, parenDepth - 1);
                yield TokenType.RBRACE;
            }
            case ',' -> TokenType.COMMA;
            case ':' -> TokenType.COLON;
            case '.' -> TokenType.DOT;
            case ';' -> TokenType.SEMICOLON;
            case '+' -> match('=') ? TokenType.PLUS_EQ : TokenType.PLUS;
            case '-' -> match('=') ? TokenType.MINUS_EQ : (match('>') ? TokenType.ARROW : TokenType.MINUS);
            case '*' -> {
                if (match('*')) {
                    yield match('=') ? TokenType.DOUBLE_STAR_EQ : TokenType.DOUBLE_STAR;
                }
                yield match('=') ? TokenType.STAR_EQ : TokenType.STAR;
            }
            case '/' -> {
                if (match('/')) {
                    yield match('=') ? TokenType.DOUBLE_SLASH_EQ : TokenType.DOUBLE_SLASH;
                }
                yield match('=') ? TokenType.SLASH_EQ : TokenType.SLASH;
            }
            case '%' -> match('=') ? TokenType.PERCENT_EQ : TokenType.PERCENT;
            case '=' -> match('=') ? TokenType.EQ_EQ : TokenType.EQ;
            case '!' -> {
                if (match('=')) {
                    yield TokenType.BANG_EQ;
                }
                if (lenient) yield TokenType.UNKNOWN;
                throw new PyError("SyntaxError", "Caractere inesperado '!' (use 'not' em Python)", startLine);
            }
            case '<' -> match('=') ? TokenType.LT_EQ : TokenType.LT;
            case '>' -> match('=') ? TokenType.GT_EQ : TokenType.GT;
            default -> {
                if (lenient) yield TokenType.UNKNOWN;
                throw new PyError("SyntaxError", "Caractere inesperado: '" + c + "'", startLine);
            }
        };

        tokens.add(new Token(type, source.substring(start, pos), null, startLine, startCol, start, pos));
    }

    private boolean isIdentStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private boolean isIdentPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private boolean isHexDigit(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private boolean isAtEnd() {
        return pos >= source.length();
    }

    private char peek() {
        return isAtEnd() ? '\0' : source.charAt(pos);
    }

    private char peekNext() {
        return pos + 1 >= source.length() ? '\0' : source.charAt(pos + 1);
    }

    private char peekAt(int offset) {
        return pos + offset >= source.length() ? '\0' : source.charAt(pos + offset);
    }

    private boolean match(char expected) {
        if (isAtEnd() || source.charAt(pos) != expected) {
            return false;
        }
        advance();
        return true;
    }

    private char advance() {
        char c = source.charAt(pos++);
        if (c == '\n') {
            line++;
            col = 1;
        } else {
            col++;
        }
        return c;
    }
}
