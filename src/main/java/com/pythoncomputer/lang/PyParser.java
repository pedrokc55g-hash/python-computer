package com.pythoncomputer.lang;

import com.pythoncomputer.lang.PyAst.*;
import java.util.ArrayList;
import java.util.List;

public final class PyParser {
    private final List<Token> tokens;
    private int current = 0;

    private PyParser(List<Token> tokens) {
        this.tokens = tokens;
    }

    public static List<Stmt> parse(String source) {
        return new PyParser(PyLexer.tokenize(source)).parseProgram();
    }

    public static Expr parseExpressionOnly(String source, int baseLine) {
        List<Token> toks = PyLexer.tokenize(source);
        PyParser p = new PyParser(toks);
        p.skipNewlines();
        Expr expr = p.parseExpression();
        return expr;
    }

    private List<Stmt> parseProgram() {
        List<Stmt> stmts = new ArrayList<>();
        skipNewlines();
        while (!isAtEnd()) {
            stmts.addAll(parseStatement());
            skipNewlines();
        }
        return stmts;
    }

    private List<Stmt> parseStatement() {
        Token t = peek();
        return switch (t.type()) {
            case IF -> List.of(parseIf());
            case WHILE -> List.of(parseWhile());
            case FOR -> List.of(parseFor());
            case DEF -> List.of(parseDef());
            case CLASS -> List.of(parseClass());
            case TRY -> List.of(parseTry());
            default -> parseSimpleStatements();
        };
    }

    private List<Stmt> parseSimpleStatements() {
        List<Stmt> list = new ArrayList<>();
        list.add(parseSimpleStatement());
        while (match(TokenType.SEMICOLON)) {
            if (check(TokenType.NEWLINE) || check(TokenType.EOF) || check(TokenType.DEDENT)) {
                break;
            }
            list.add(parseSimpleStatement());
        }
        if (!check(TokenType.EOF) && !check(TokenType.DEDENT)) {
            consume(TokenType.NEWLINE, "Esperada quebra de linha apos instrucao");
        }
        return list;
    }

    private Stmt parseSimpleStatement() {
        Token t = peek();
        return switch (t.type()) {
            case PASS -> {
                advance();
                yield new Stmt.Pass(t.line());
            }
            case BREAK -> {
                advance();
                yield new Stmt.Break(t.line());
            }
            case CONTINUE -> {
                advance();
                yield new Stmt.Continue(t.line());
            }
            case RETURN -> {
                advance();
                Expr val = null;
                if (!check(TokenType.NEWLINE) && !check(TokenType.SEMICOLON) && !check(TokenType.EOF) && !check(TokenType.DEDENT)) {
                    val = parseExprOrTuple();
                }
                yield new Stmt.Return(val, t.line());
            }
            case IMPORT -> parseImport();
            case FROM -> parseFromImport();
            case RAISE -> {
                advance();
                Expr val = null;
                if (!check(TokenType.NEWLINE) && !check(TokenType.SEMICOLON) && !check(TokenType.EOF)) {
                    val = parseExpression();
                }
                yield new Stmt.Raise(val, t.line());
            }
            case GLOBAL -> {
                advance();
                List<String> names = new ArrayList<>();
                names.add(consume(TokenType.IDENT, "Esperado nome de variavel apos 'global'").lexeme());
                while (match(TokenType.COMMA)) {
                    names.add(consume(TokenType.IDENT, "Esperado nome de variavel").lexeme());
                }
                yield new Stmt.Global(names, t.line());
            }
            case DEL -> {
                advance();
                Expr targetExpr = parsePostfix();
                yield new Stmt.Del(toAssignTarget(targetExpr), t.line());
            }
            default -> parseAssignOrExpr();
        };
    }

    private Stmt parseAssignOrExpr() {
        int line = peek().line();
        Expr first = parseExpression();

        // Check for tuple targets: a, b = ...
        if (check(TokenType.COMMA)) {
            List<Expr> items = new ArrayList<>();
            items.add(first);
            while (match(TokenType.COMMA)) {
                if (check(TokenType.EQ) || check(TokenType.NEWLINE) || check(TokenType.SEMICOLON) || check(TokenType.EOF)) {
                    break;
                }
                items.add(parseExpression());
            }
            if (match(TokenType.EQ)) {
                List<AssignTarget> targets = new ArrayList<>();
                for (Expr e : items) {
                    targets.add(toAssignTarget(e));
                }
                Expr rhs = parseExprOrTuple();
                return new Stmt.Assign(targets, rhs, line);
            }
            return new Stmt.ExprStmt(new Expr.TupleExpr(items, line), line);
        }

        if (match(TokenType.EQ)) {
            AssignTarget target = toAssignTarget(first);
            Expr rhs = parseExprOrTuple();
            return new Stmt.Assign(List.of(target), rhs, line);
        }

        if (isAugAssignOp(peek().type())) {
            TokenType op = advance().type();
            AssignTarget target = toAssignTarget(first);
            Expr rhs = parseExpression();
            return new Stmt.AugAssign(target, op, rhs, line);
        }

        return new Stmt.ExprStmt(first, line);
    }

    private boolean isAugAssignOp(TokenType type) {
        return switch (type) {
            case PLUS_EQ, MINUS_EQ, STAR_EQ, SLASH_EQ, DOUBLE_SLASH_EQ, PERCENT_EQ, DOUBLE_STAR_EQ -> true;
            default -> false;
        };
    }

    private AssignTarget toAssignTarget(Expr expr) {
        if (expr instanceof Expr.Ident id) {
            return new AssignTarget.Var(id.name(), id.line());
        }
        if (expr instanceof Expr.GetAttr attr) {
            return new AssignTarget.Attr(attr.object(), attr.attr(), attr.line());
        }
        if (expr instanceof Expr.GetIndex idx) {
            return new AssignTarget.Index(idx.object(), idx.index(), idx.line());
        }
        throw new PyError("SyntaxError", "Alvo de atribuicao invalido", expr.line());
    }

    private Stmt parseIf() {
        Token ifTok = consume(TokenType.IF, "Esperado 'if'");
        List<Branch> branches = new ArrayList<>();
        Expr cond = parseExpression();
        consume(TokenType.COLON, "Esperado ':' apos condicao do if");
        List<Stmt> body = parseSuite();
        branches.add(new Branch(cond, body, ifTok.line()));

        while (match(TokenType.ELIF)) {
            int elifLine = previous().line();
            Expr elifCond = parseExpression();
            consume(TokenType.COLON, "Esperado ':' apos condicao do elif");
            List<Stmt> elifBody = parseSuite();
            branches.add(new Branch(elifCond, elifBody, elifLine));
        }

        List<Stmt> elseBody = List.of();
        if (match(TokenType.ELSE)) {
            consume(TokenType.COLON, "Esperado ':' apos else");
            elseBody = parseSuite();
        }
        return new Stmt.If(branches, elseBody, ifTok.line());
    }

    private Stmt parseWhile() {
        Token tok = consume(TokenType.WHILE, "Esperado 'while'");
        Expr cond = parseExpression();
        consume(TokenType.COLON, "Esperado ':' apos condicao do while");
        List<Stmt> body = parseSuite();
        return new Stmt.While(cond, body, tok.line());
    }

    private Stmt parseFor() {
        Token tok = consume(TokenType.FOR, "Esperado 'for'");
        List<AssignTarget> targets = parseForTargets();
        consume(TokenType.IN, "Esperado 'in' no laco for");
        Expr iterable = parseExprOrTuple();
        consume(TokenType.COLON, "Esperado ':' no laco for");
        List<Stmt> body = parseSuite();
        return new Stmt.For(targets, iterable, body, tok.line());
    }

    private List<AssignTarget> parseForTargets() {
        List<AssignTarget> targets = new ArrayList<>();
        Token first = consume(TokenType.IDENT, "Esperada variavel de iteracao apos 'for'");
        targets.add(new AssignTarget.Var(first.lexeme(), first.line()));
        while (match(TokenType.COMMA)) {
            if (check(TokenType.IN)) break;
            Token next = consume(TokenType.IDENT, "Esperada variavel de iteracao");
            targets.add(new AssignTarget.Var(next.lexeme(), next.line()));
        }
        return targets;
    }

    private Stmt parseDef() {
        Token tok = consume(TokenType.DEF, "Esperado 'def'");
        String name = consume(TokenType.IDENT, "Esperado nome da funcao").lexeme();
        consume(TokenType.LPAREN, "Esperado '(' apos nome da funcao");
        List<Param> params = parseParamList(TokenType.RPAREN);
        consume(TokenType.RPAREN, "Esperado ')' apos parametros");
        if (match(TokenType.ARROW)) {
            // Optional return type annotation: ignore
            parseExpression();
        }
        consume(TokenType.COLON, "Esperado ':' apos declaracao da funcao");
        List<Stmt> body = parseSuite();
        return new Stmt.Def(name, params, body, tok.line());
    }

    private List<Param> parseParamList(TokenType endToken) {
        List<Param> params = new ArrayList<>();
        boolean sawDefault = false;
        while (!check(endToken) && !isAtEnd()) {
            Token pName = consume(TokenType.IDENT, "Esperado nome do parametro");
            if (endToken != TokenType.COLON && match(TokenType.COLON)) {
                // Optional type annotation: ignore
                parseExpression();
            }
            Expr defVal = null;
            if (match(TokenType.EQ)) {
                sawDefault = true;
                defVal = parseExpression();
            } else if (sawDefault) {
                throw new PyError("SyntaxError", "Parametro sem valor padrao apos parametro com valor padrao", pName.line());
            }
            params.add(new Param(pName.lexeme(), defVal));
            if (!match(TokenType.COMMA)) {
                break;
            }
        }
        return params;
    }

    private Stmt parseClass() {
        Token tok = consume(TokenType.CLASS, "Esperado 'class'");
        String name = consume(TokenType.IDENT, "Esperado nome da classe").lexeme();
        if (match(TokenType.LPAREN)) {
            while (!check(TokenType.RPAREN) && !isAtEnd()) {
                advance();
            }
            consume(TokenType.RPAREN, "Esperado ')'");
        }
        consume(TokenType.COLON, "Esperado ':' apos nome da classe");
        List<Stmt> body = parseSuite();
        return new Stmt.ClassDef(name, body, tok.line());
    }

    private Stmt parseImport() {
        Token tok = consume(TokenType.IMPORT, "Esperado 'import'");
        StringBuilder mod = new StringBuilder(consume(TokenType.IDENT, "Esperado nome do modulo").lexeme());
        while (match(TokenType.DOT)) {
            mod.append('.').append(consume(TokenType.IDENT, "Esperado submodulo").lexeme());
        }
        String alias = null;
        if (match(TokenType.AS)) {
            alias = consume(TokenType.IDENT, "Esperado apelido apos 'as'").lexeme();
        }
        return new Stmt.Import(mod.toString(), alias, tok.line());
    }

    private Stmt parseFromImport() {
        Token tok = consume(TokenType.FROM, "Esperado 'from'");
        StringBuilder mod = new StringBuilder(consume(TokenType.IDENT, "Esperado nome do modulo").lexeme());
        while (match(TokenType.DOT)) {
            mod.append('.').append(consume(TokenType.IDENT, "Esperado submodulo").lexeme());
        }
        consume(TokenType.IMPORT, "Esperado 'import'");
        List<ImportItem> items = new ArrayList<>();
        boolean parens = match(TokenType.LPAREN);
        if (match(TokenType.STAR)) {
            items.add(new ImportItem("*", "*"));
        } else {
            do {
                if (parens && check(TokenType.RPAREN)) break;
                String name = consume(TokenType.IDENT, "Esperado nome a importar").lexeme();
                String alias = name;
                if (match(TokenType.AS)) {
                    alias = consume(TokenType.IDENT, "Esperado apelido apos 'as'").lexeme();
                }
                items.add(new ImportItem(name, alias));
            } while (match(TokenType.COMMA));
        }
        if (parens) {
            consume(TokenType.RPAREN, "Esperado ')'");
        }
        return new Stmt.FromImport(mod.toString(), items, tok.line());
    }

    private Stmt parseTry() {
        Token tok = consume(TokenType.TRY, "Esperado 'try'");
        consume(TokenType.COLON, "Esperado ':' apos try");
        List<Stmt> tryBody = parseSuite();

        String exceptType = null;
        String exceptVar = null;
        List<Stmt> exceptBody = List.of();
        if (match(TokenType.EXCEPT)) {
            if (!check(TokenType.COLON)) {
                exceptType = consume(TokenType.IDENT, "Esperado tipo da excecao").lexeme();
                if (match(TokenType.AS)) {
                    exceptVar = consume(TokenType.IDENT, "Esperado nome da variavel apos 'as'").lexeme();
                }
            }
            consume(TokenType.COLON, "Esperado ':' apos except");
            exceptBody = parseSuite();
        }

        List<Stmt> finallyBody = List.of();
        if (match(TokenType.FINALLY)) {
            consume(TokenType.COLON, "Esperado ':' apos finally");
            finallyBody = parseSuite();
        }

        if (exceptBody.isEmpty() && finallyBody.isEmpty()) {
            throw new PyError("SyntaxError", "Bloco 'try' precisa de 'except' ou 'finally'", tok.line());
        }
        return new Stmt.TryExcept(tryBody, exceptType, exceptVar, exceptBody, finallyBody, tok.line());
    }

    private List<Stmt> parseSuite() {
        if (match(TokenType.NEWLINE)) {
            consume(TokenType.INDENT, "Esperado bloco indentado");
            List<Stmt> stmts = new ArrayList<>();
            skipNewlines();
            while (!check(TokenType.DEDENT) && !isAtEnd()) {
                stmts.addAll(parseStatement());
                skipNewlines();
            }
            consume(TokenType.DEDENT, "Esperado fim do bloco indentado");
            return stmts;
        }
        return parseSimpleStatements();
    }

    // ==================== EXPRESSIONS ====================

    private Expr parseExprOrTuple() {
        int line = peek().line();
        Expr first = parseExpression();
        if (check(TokenType.COMMA)) {
            List<Expr> items = new ArrayList<>();
            items.add(first);
            while (match(TokenType.COMMA)) {
                if (check(TokenType.NEWLINE) || check(TokenType.COLON) || check(TokenType.SEMICOLON)
                        || check(TokenType.RPAREN) || check(TokenType.RBRACKET) || check(TokenType.EOF)) {
                    break;
                }
                items.add(parseExpression());
            }
            return new Expr.TupleExpr(items, line);
        }
        return first;
    }

    private Expr parseExpression() {
        if (match(TokenType.LAMBDA)) {
            int line = previous().line();
            List<Param> params = parseParamList(TokenType.COLON);
            consume(TokenType.COLON, "Esperado ':' na expressao lambda");
            Expr body = parseExpression();
            return new Expr.Lambda(params, body, line);
        }
        Expr expr = parseOr();
        if (match(TokenType.IF)) {
            int line = previous().line();
            Expr cond = parseOr();
            consume(TokenType.ELSE, "Esperado 'else' na expressao condicional");
            Expr falseExpr = parseExpression();
            return new Expr.Ternary(expr, cond, falseExpr, line);
        }
        return expr;
    }

    private Expr parseOr() {
        Expr expr = parseAnd();
        while (match(TokenType.OR)) {
            Token op = previous();
            Expr right = parseAnd();
            expr = new Expr.BoolOp(expr, op.type(), right, op.line());
        }
        return expr;
    }

    private Expr parseAnd() {
        Expr expr = parseNot();
        while (match(TokenType.AND)) {
            Token op = previous();
            Expr right = parseNot();
            expr = new Expr.BoolOp(expr, op.type(), right, op.line());
        }
        return expr;
    }

    private Expr parseNot() {
        if (match(TokenType.NOT)) {
            Token op = previous();
            return new Expr.Unary(TokenType.NOT, parseNot(), op.line());
        }
        return parseComparison();
    }

    private Expr parseComparison() {
        Expr left = parseAdd();
        List<CompOp> ops = new ArrayList<>();
        List<Expr> comparators = new ArrayList<>();
        int line = left.line();

        while (true) {
            CompOp op = matchCompOp();
            if (op == null) break;
            ops.add(op);
            comparators.add(parseAdd());
        }

        if (ops.isEmpty()) {
            return left;
        }
        return new Expr.Compare(left, ops, comparators, line);
    }

    private CompOp matchCompOp() {
        if (match(TokenType.EQ_EQ)) return CompOp.EQ;
        if (match(TokenType.BANG_EQ)) return CompOp.NEQ;
        if (match(TokenType.LT)) return CompOp.LT;
        if (match(TokenType.LT_EQ)) return CompOp.LTE;
        if (match(TokenType.GT)) return CompOp.GT;
        if (match(TokenType.GT_EQ)) return CompOp.GTE;
        if (match(TokenType.IN)) return CompOp.IN;
        if (check(TokenType.NOT) && peekNext().type() == TokenType.IN) {
            advance();
            advance();
            return CompOp.NOT_IN;
        }
        if (match(TokenType.IS)) {
            if (match(TokenType.NOT)) return CompOp.IS_NOT;
            return CompOp.IS;
        }
        return null;
    }

    private Expr parseAdd() {
        Expr expr = parseMul();
        while (match(TokenType.PLUS, TokenType.MINUS)) {
            Token op = previous();
            Expr right = parseMul();
            expr = new Expr.Binary(expr, op.type(), right, op.line());
        }
        return expr;
    }

    private Expr parseMul() {
        Expr expr = parseUnary();
        while (match(TokenType.STAR, TokenType.SLASH, TokenType.DOUBLE_SLASH, TokenType.PERCENT)) {
            Token op = previous();
            Expr right = parseUnary();
            expr = new Expr.Binary(expr, op.type(), right, op.line());
        }
        return expr;
    }

    private Expr parseUnary() {
        if (match(TokenType.MINUS, TokenType.PLUS)) {
            Token op = previous();
            return new Expr.Unary(op.type(), parseUnary(), op.line());
        }
        return parsePower();
    }

    private Expr parsePower() {
        Expr expr = parsePostfix();
        if (match(TokenType.DOUBLE_STAR)) {
            Token op = previous();
            Expr right = parseUnary();
            return new Expr.Binary(expr, op.type(), right, op.line());
        }
        return expr;
    }

    private Expr parsePostfix() {
        Expr expr = parsePrimary();
        while (true) {
            if (match(TokenType.DOT)) {
                Token attr = consume(TokenType.IDENT, "Esperado nome do atributo apos '.'");
                expr = new Expr.GetAttr(expr, attr.lexeme(), attr.line());
            } else if (match(TokenType.LPAREN)) {
                int line = previous().line();
                List<Expr> posArgs = new ArrayList<>();
                List<KwArg> kwArgs = new ArrayList<>();
                boolean sawKw = false;
                while (!check(TokenType.RPAREN) && !isAtEnd()) {
                    if (check(TokenType.IDENT) && peekNext().type() == TokenType.EQ) {
                        sawKw = true;
                        String kw = advance().lexeme();
                        advance(); // '='
                        kwArgs.add(new KwArg(kw, parseExpression()));
                    } else {
                        if (sawKw) {
                            throw new PyError("SyntaxError", "Argumento posicional apos argumento nomeado", peek().line());
                        }
                        posArgs.add(parseExpression());
                    }
                    if (!match(TokenType.COMMA)) {
                        break;
                    }
                }
                consume(TokenType.RPAREN, "Esperado ')' apos argumentos");
                expr = new Expr.Call(expr, posArgs, kwArgs, line);
            } else if (match(TokenType.LBRACKET)) {
                int line = previous().line();
                expr = parseIndexOrSlice(expr, line);
            } else {
                break;
            }
        }
        return expr;
    }

    private Expr parseIndexOrSlice(Expr object, int line) {
        Expr start = null;
        if (!check(TokenType.COLON)) {
            start = parseExpression();
            if (!check(TokenType.COLON)) {
                consume(TokenType.RBRACKET, "Esperado ']'");
                return new Expr.GetIndex(object, start, line);
            }
        }
        consume(TokenType.COLON, "Esperado ':' no slice");
        Expr end = null;
        if (!check(TokenType.COLON) && !check(TokenType.RBRACKET)) {
            end = parseExpression();
        }
        Expr step = null;
        if (match(TokenType.COLON)) {
            if (!check(TokenType.RBRACKET)) {
                step = parseExpression();
            }
        }
        consume(TokenType.RBRACKET, "Esperado ']'");
        return new Expr.Slice(object, start, end, step, line);
    }

    private Expr parsePrimary() {
        Token t = peek();
        switch (t.type()) {
            case INT, FLOAT, STRING, TRUE, FALSE -> {
                advance();
                return new Expr.Literal(t.literal(), t.line());
            }
            case NONE -> {
                advance();
                return new Expr.Literal(null, t.line());
            }
            case FSTRING -> {
                advance();
                return parseFString((String) t.literal(), t.line());
            }
            case IDENT -> {
                advance();
                return new Expr.Ident(t.lexeme(), t.line());
            }
            case LPAREN -> {
                advance();
                if (match(TokenType.RPAREN)) {
                    return new Expr.TupleExpr(List.of(), t.line());
                }
                Expr first = parseExpression();
                if (match(TokenType.COMMA)) {
                    List<Expr> items = new ArrayList<>();
                    items.add(first);
                    while (!check(TokenType.RPAREN) && !isAtEnd()) {
                        items.add(parseExpression());
                        if (!match(TokenType.COMMA)) break;
                    }
                    consume(TokenType.RPAREN, "Esperado ')'");
                    return new Expr.TupleExpr(items, t.line());
                }
                consume(TokenType.RPAREN, "Esperado ')'");
                return first;
            }
            case LBRACKET -> {
                advance();
                if (match(TokenType.RBRACKET)) {
                    return new Expr.ListExpr(List.of(), t.line());
                }
                Expr first = parseExpression();
                if (match(TokenType.FOR)) {
                    List<AssignTarget> targets = parseForTargets();
                    consume(TokenType.IN, "Esperado 'in' na list comprehension");
                    Expr iterable = parseOr();
                    Expr cond = null;
                    if (match(TokenType.IF)) {
                        cond = parseOr();
                    }
                    consume(TokenType.RBRACKET, "Esperado ']' na list comprehension");
                    return new Expr.ListComp(first, targets, iterable, cond, t.line());
                }
                List<Expr> elems = new ArrayList<>();
                elems.add(first);
                while (match(TokenType.COMMA)) {
                    if (check(TokenType.RBRACKET)) break;
                    elems.add(parseExpression());
                }
                consume(TokenType.RBRACKET, "Esperado ']'");
                return new Expr.ListExpr(elems, t.line());
            }
            case LBRACE -> {
                advance();
                List<DictEntry> entries = new ArrayList<>();
                while (!check(TokenType.RBRACE) && !isAtEnd()) {
                    Expr key = parseExpression();
                    consume(TokenType.COLON, "Esperado ':' no dicionario");
                    Expr val = parseExpression();
                    entries.add(new DictEntry(key, val));
                    if (!match(TokenType.COMMA)) break;
                }
                consume(TokenType.RBRACE, "Esperado '}'");
                return new Expr.DictExpr(entries, t.line());
            }
            default -> throw new PyError("SyntaxError", "Token inesperado: '" + t.lexeme() + "'", t.line());
        }
    }

    private Expr.FString parseFString(String raw, int line) {
        List<FStringPart> parts = new ArrayList<>();
        StringBuilder lit = new StringBuilder();
        int i = 0;
        while (i < raw.length()) {
            char c = raw.charAt(i);
            if (c == '{') {
                if (i + 1 < raw.length() && raw.charAt(i + 1) == '{') {
                    lit.append('{');
                    i += 2;
                    continue;
                }
                if (!lit.isEmpty()) {
                    parts.add(new FStringPart(false, lit.toString(), null, null));
                    lit.setLength(0);
                }
                int depth = 1;
                int start = i + 1;
                int colonPos = -1;
                i++;
                while (i < raw.length() && depth > 0) {
                    char ch = raw.charAt(i);
                    if (ch == '{') depth++;
                    else if (ch == '}') depth--;
                    else if (ch == ':' && depth == 1 && colonPos < 0) colonPos = i;
                    if (depth > 0) i++;
                }
                if (depth != 0) {
                    throw new PyError("SyntaxError", "Chave '{' nao fechada em f-string", line);
                }
                String exprText = (colonPos >= 0 ? raw.substring(start, colonPos) : raw.substring(start, i)).trim();
                String fmtSpec = colonPos >= 0 ? raw.substring(colonPos + 1, i) : null;
                if (exprText.isEmpty()) {
                    throw new PyError("SyntaxError", "Expressao vazia em f-string", line);
                }
                Expr inner = parseExpressionOnly(exprText, line);
                parts.add(new FStringPart(true, null, inner, fmtSpec));
                i++; // skip '}'
            } else if (c == '}') {
                if (i + 1 < raw.length() && raw.charAt(i + 1) == '}') {
                    lit.append('}');
                    i += 2;
                } else {
                    throw new PyError("SyntaxError", "Chave '}' isolada em f-string", line);
                }
            } else {
                lit.append(c);
                i++;
            }
        }
        if (!lit.isEmpty()) {
            parts.add(new FStringPart(false, lit.toString(), null, null));
        }
        return new Expr.FString(parts, line);
    }

    // ==================== HELPERS ====================

    private void skipNewlines() {
        while (match(TokenType.NEWLINE)) {
            // skip
        }
    }

    private boolean match(TokenType... types) {
        for (TokenType t : types) {
            if (check(t)) {
                advance();
                return true;
            }
        }
        return false;
    }

    private boolean check(TokenType type) {
        return !isAtEnd() && peek().type() == type;
    }

    private Token consume(TokenType type, String msg) {
        if (check(type)) {
            return advance();
        }
        Token t = peek();
        throw new PyError("SyntaxError", msg + " (encontrado '" + t.lexeme() + "')", t.line());
    }

    private Token advance() {
        if (!isAtEnd()) current++;
        return previous();
    }

    private boolean isAtEnd() {
        return peek().type() == TokenType.EOF;
    }

    private Token peek() {
        return tokens.get(current);
    }

    private Token peekNext() {
        return current + 1 < tokens.size() ? tokens.get(current + 1) : tokens.get(tokens.size() - 1);
    }

    private Token previous() {
        return tokens.get(current - 1);
    }
}
