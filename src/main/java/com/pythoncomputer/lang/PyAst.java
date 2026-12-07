package com.pythoncomputer.lang;

import java.util.List;

public final class PyAst {
    private PyAst() {}

    public record Param(String name, Expr defaultValue) {}
    public record KwArg(String name, Expr value) {}
    public record Branch(Expr condition, List<Stmt> body, int line) {}
    public record ImportItem(String name, String alias) {}
    public record DictEntry(Expr key, Expr value) {}
    public record FStringPart(boolean isExpr, String text, Expr expr, String formatSpec) {}

    public enum CompOp {
        EQ, NEQ, LT, LTE, GT, GTE, IN, NOT_IN, IS, IS_NOT
    }

    public sealed interface AssignTarget {
        int line();
        record Var(String name, int line) implements AssignTarget {}
        record Attr(Expr object, String attr, int line) implements AssignTarget {}
        record Index(Expr object, Expr index, int line) implements AssignTarget {}
    }

    public sealed interface Stmt {
        int line();
        record ExprStmt(Expr expr, int line) implements Stmt {}
        record Assign(List<AssignTarget> targets, Expr value, int line) implements Stmt {}
        record AugAssign(AssignTarget target, TokenType op, Expr value, int line) implements Stmt {}
        record If(List<Branch> branches, List<Stmt> elseBody, int line) implements Stmt {}
        record While(Expr condition, List<Stmt> body, int line) implements Stmt {}
        record For(List<AssignTarget> targets, Expr iterable, List<Stmt> body, int line) implements Stmt {}
        record Break(int line) implements Stmt {}
        record Continue(int line) implements Stmt {}
        record Pass(int line) implements Stmt {}
        record Return(Expr value, int line) implements Stmt {}
        record Def(String name, List<Param> params, List<Stmt> body, int line) implements Stmt {}
        record ClassDef(String name, List<Stmt> body, int line) implements Stmt {}
        record Import(String moduleName, String alias, int line) implements Stmt {}
        record FromImport(String moduleName, List<ImportItem> items, int line) implements Stmt {}
        record TryExcept(List<Stmt> tryBody, String exceptType, String exceptVar, List<Stmt> exceptBody, List<Stmt> finallyBody, int line) implements Stmt {}
        record Raise(Expr value, int line) implements Stmt {}
        record Global(List<String> names, int line) implements Stmt {}
        record Del(AssignTarget target, int line) implements Stmt {}
    }

    public sealed interface Expr {
        int line();
        record Literal(Object value, int line) implements Expr {}
        record FString(List<FStringPart> parts, int line) implements Expr {}
        record Ident(String name, int line) implements Expr {}
        record Unary(TokenType op, Expr right, int line) implements Expr {}
        record Binary(Expr left, TokenType op, Expr right, int line) implements Expr {}
        record BoolOp(Expr left, TokenType op, Expr right, int line) implements Expr {}
        record Compare(Expr left, List<CompOp> ops, List<Expr> comparators, int line) implements Expr {}
        record Call(Expr callee, List<Expr> posArgs, List<KwArg> kwArgs, int line) implements Expr {}
        record GetAttr(Expr object, String attr, int line) implements Expr {}
        record GetIndex(Expr object, Expr index, int line) implements Expr {}
        record Slice(Expr object, Expr start, Expr end, Expr step, int line) implements Expr {}
        record ListExpr(List<Expr> elements, int line) implements Expr {}
        record TupleExpr(List<Expr> elements, int line) implements Expr {}
        record DictExpr(List<DictEntry> entries, int line) implements Expr {}
        record Ternary(Expr trueExpr, Expr condition, Expr falseExpr, int line) implements Expr {}
        record Lambda(List<Param> params, Expr body, int line) implements Expr {}
        record ListComp(Expr element, List<AssignTarget> targets, Expr iterable, Expr condition, int line) implements Expr {}
    }
}
