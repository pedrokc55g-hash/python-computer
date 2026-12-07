package com.pythoncomputer.lang;

public record Token(
        TokenType type,
        String lexeme,
        Object literal,
        int line,
        int col,
        int startOffset,
        int endOffset
) {
    public boolean isKeyword() {
        return switch (type) {
            case DEF, CLASS, IF, ELIF, ELSE, WHILE, FOR, IN,
                 BREAK, CONTINUE, PASS, RETURN,
                 IMPORT, FROM, AS,
                 AND, OR, NOT, IS,
                 TRUE, FALSE, NONE,
                 TRY, EXCEPT, FINALLY, RAISE,
                 GLOBAL, LAMBDA, DEL -> true;
            default -> false;
        };
    }
}
