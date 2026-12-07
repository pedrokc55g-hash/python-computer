package com.pythoncomputer.lang;

public enum TokenType {
    // Indentation & structure
    INDENT, DEDENT, NEWLINE, EOF,

    // Literals & identifiers
    INT, FLOAT, STRING, FSTRING, IDENT, COMMENT,

    // Keywords
    DEF, CLASS, IF, ELIF, ELSE, WHILE, FOR, IN,
    BREAK, CONTINUE, PASS, RETURN,
    IMPORT, FROM, AS,
    AND, OR, NOT, IS,
    TRUE, FALSE, NONE,
    TRY, EXCEPT, FINALLY, RAISE,
    GLOBAL, LAMBDA, DEL,

    // Operators
    PLUS, MINUS, STAR, SLASH, DOUBLE_SLASH, PERCENT, DOUBLE_STAR,
    EQ, EQ_EQ, BANG_EQ, LT, LT_EQ, GT, GT_EQ,
    PLUS_EQ, MINUS_EQ, STAR_EQ, SLASH_EQ, DOUBLE_SLASH_EQ, PERCENT_EQ, DOUBLE_STAR_EQ,

    // Delimiters
    LPAREN, RPAREN, LBRACKET, RBRACKET, LBRACE, RBRACE,
    COMMA, COLON, DOT, SEMICOLON, ARROW,

    // Fallback for lenient highlight mode
    UNKNOWN
}
