package com.pythoncomputer.lang;

import com.pythoncomputer.lang.PyAst.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public final class PyCompiler {
    private static final class LoopContext {
        final int continueTarget;
        final boolean hasIteratorOnStack;
        final List<Integer> breakJumps = new ArrayList<>();

        LoopContext(int continueTarget, boolean hasIteratorOnStack) {
            this.continueTarget = continueTarget;
            this.hasIteratorOnStack = hasIteratorOnStack;
        }
    }

    private final PyChunk chunk;
    private final Deque<LoopContext> loops = new ArrayDeque<>();

    private PyCompiler(String name) {
        this.chunk = new PyChunk(name);
    }

    public static PyChunk compile(String name, String source) {
        List<Stmt> stmts = PyParser.parse(source);
        return compileStmts(name, stmts, false);
    }

    public static PyChunk compileStmts(String name, List<Stmt> stmts, boolean implicitReturnNone) {
        PyCompiler c = new PyCompiler(name);
        for (Stmt s : stmts) {
            c.compileStmt(s);
        }
        int lastLine = stmts.isEmpty() ? 1 : stmts.get(stmts.size() - 1).line();
        if (implicitReturnNone) {
            int noneIdx = c.chunk.addConst(null);
            c.chunk.emit(OpCode.PUSH_CONST, noneIdx, lastLine);
            c.chunk.emit(OpCode.RETURN, lastLine);
        } else {
            int noneIdx = c.chunk.addConst(null);
            c.chunk.emit(OpCode.PUSH_CONST, noneIdx, lastLine);
            c.chunk.emit(OpCode.RETURN, lastLine);
        }
        return c.chunk;
    }

    private void compileStmt(Stmt stmt) {
        switch (stmt) {
            case Stmt.Pass ignored -> {}
            case Stmt.ExprStmt s -> {
                compileExpr(s.expr());
                chunk.emit(OpCode.POP, s.line());
            }
            case Stmt.Assign s -> {
                compileExpr(s.value());
                compileAssignTargets(s.targets(), s.line());
            }
            case Stmt.AugAssign s -> compileAugAssign(s);
            case Stmt.If s -> compileIf(s);
            case Stmt.While s -> compileWhile(s);
            case Stmt.For s -> compileFor(s);
            case Stmt.Break s -> {
                if (loops.isEmpty()) {
                    throw new PyError("SyntaxError", "'break' fora de um laco", s.line());
                }
                LoopContext loop = loops.peek();
                if (loop.hasIteratorOnStack) {
                    chunk.emit(OpCode.POP, s.line());
                }
                int j = chunk.emit(OpCode.JUMP, 0, s.line());
                loop.breakJumps.add(j);
            }
            case Stmt.Continue s -> {
                if (loops.isEmpty()) {
                    throw new PyError("SyntaxError", "'continue' fora de um laco", s.line());
                }
                chunk.emit(OpCode.JUMP, loops.peek().continueTarget, s.line());
            }
            case Stmt.Return s -> {
                if (s.value() != null) {
                    compileExpr(s.value());
                } else {
                    chunk.emit(OpCode.PUSH_CONST, chunk.addConst(null), s.line());
                }
                chunk.emit(OpCode.RETURN, s.line());
            }
            case Stmt.Def s -> {
                compileFunctionCreation(s.name(), s.params(), s.body(), s.line());
                chunk.emit(OpCode.STORE_NAME, chunk.addConst(s.name()), s.line());
            }
            case Stmt.ClassDef s -> {
                PyChunk bodyChunk = compileStmts("class " + s.name(), s.body(), true);
                int idx = chunk.addConst(new PyChunk.ClassTemplate(s.name(), bodyChunk));
                chunk.emit(OpCode.MAKE_CLASS, idx, s.line());
                chunk.emit(OpCode.STORE_NAME, chunk.addConst(s.name()), s.line());
            }
            case Stmt.Import s -> {
                boolean dottedNoAlias = s.alias() == null && s.moduleName().contains(".");
                String loadSpec = dottedNoAlias ? "pkg:" + s.moduleName() : s.moduleName();
                chunk.emit(OpCode.IMPORT_MODULE, chunk.addConst(loadSpec), s.line());
                String bindName = s.alias() != null ? s.alias() : s.moduleName().split("\\.")[0];
                chunk.emit(OpCode.STORE_NAME, chunk.addConst(bindName), s.line());
            }
            case Stmt.FromImport s -> {
                chunk.emit(OpCode.IMPORT_MODULE, chunk.addConst(s.moduleName()), s.line());
                for (ImportItem item : s.items()) {
                    if ("*".equals(item.name())) {
                        chunk.emit(OpCode.IMPORT_FROM, chunk.addConst("*"), s.line());
                        chunk.emit(OpCode.POP, s.line());
                    } else {
                        chunk.emit(OpCode.IMPORT_FROM, chunk.addConst(item.name()), s.line());
                        chunk.emit(OpCode.STORE_NAME, chunk.addConst(item.alias()), s.line());
                    }
                }
                chunk.emit(OpCode.POP, s.line()); // pop module
            }
            case Stmt.TryExcept s -> compileTry(s);
            case Stmt.Raise s -> {
                if (s.value() != null) {
                    compileExpr(s.value());
                } else {
                    chunk.emit(OpCode.PUSH_CONST, chunk.addConst("RuntimeError"), s.line());
                }
                chunk.emit(OpCode.RAISE, s.line());
            }
            case Stmt.Global s -> {
                for (String name : s.names()) {
                    chunk.emit(OpCode.DECLARE_GLOBAL, chunk.addConst(name), s.line());
                }
            }
            case Stmt.Del s -> {
                switch (s.target()) {
                    case AssignTarget.Var v -> chunk.emit(OpCode.DELETE_NAME, chunk.addConst(v.name()), s.line());
                    case AssignTarget.Index idx -> {
                        compileExpr(idx.object());
                        compileExpr(idx.index());
                        chunk.emit(OpCode.DELETE_INDEX, s.line());
                    }
                    case AssignTarget.Attr ignored -> throw new PyError("SyntaxError", "del em atributo nao suportado", s.line());
                }
            }
        }
    }

    private void compileAssignTargets(List<AssignTarget> targets, int line) {
        if (targets.size() == 1) {
            compileStoreTarget(targets.get(0));
            return;
        }
        chunk.emit(OpCode.UNPACK_SEQ, targets.size(), line);
        for (AssignTarget target : targets) {
            compileStoreTarget(target);
        }
    }

    private void compileStoreTarget(AssignTarget target) {
        // Expects value on top of stack; consumes it
        switch (target) {
            case AssignTarget.Var v -> chunk.emit(OpCode.STORE_NAME, chunk.addConst(v.name()), v.line());
            case AssignTarget.Attr a -> {
                compileExpr(a.object());
                chunk.emit(OpCode.SET_ATTR, chunk.addConst(a.attr()), a.line());
            }
            case AssignTarget.Index idx -> {
                compileExpr(idx.object());
                compileExpr(idx.index());
                chunk.emit(OpCode.SET_INDEX, idx.line());
            }
        }
    }

    private void compileAugAssign(Stmt.AugAssign s) {
        OpCode op = switch (s.op()) {
            case PLUS_EQ -> OpCode.ADD;
            case MINUS_EQ -> OpCode.SUB;
            case STAR_EQ -> OpCode.MUL;
            case SLASH_EQ -> OpCode.DIV;
            case DOUBLE_SLASH_EQ -> OpCode.FLOOR_DIV;
            case PERCENT_EQ -> OpCode.MOD;
            case DOUBLE_STAR_EQ -> OpCode.POW;
            default -> throw new PyError("SyntaxError", "Operador de atribuicao invalido", s.line());
        };
        switch (s.target()) {
            case AssignTarget.Var v -> {
                chunk.emit(OpCode.LOAD_NAME, chunk.addConst(v.name()), s.line());
                compileExpr(s.value());
                chunk.emit(op, s.line());
                chunk.emit(OpCode.STORE_NAME, chunk.addConst(v.name()), s.line());
            }
            case AssignTarget.Attr a -> {
                compileExpr(a.object());
                chunk.emit(OpCode.GET_ATTR, chunk.addConst(a.attr()), s.line());
                compileExpr(s.value());
                chunk.emit(op, s.line());
                compileExpr(a.object());
                chunk.emit(OpCode.SET_ATTR, chunk.addConst(a.attr()), s.line());
            }
            case AssignTarget.Index idx -> {
                compileExpr(idx.object());
                compileExpr(idx.index());
                chunk.emit(OpCode.GET_INDEX, s.line());
                compileExpr(s.value());
                chunk.emit(op, s.line());
                compileExpr(idx.object());
                compileExpr(idx.index());
                chunk.emit(OpCode.SET_INDEX, s.line());
            }
        }
    }

    private void compileIf(Stmt.If s) {
        List<Integer> endJumps = new ArrayList<>();
        for (Branch b : s.branches()) {
            compileExpr(b.condition());
            int jumpFalse = chunk.emit(OpCode.JUMP_IF_FALSE, 0, b.line());
            for (Stmt st : b.body()) {
                compileStmt(st);
            }
            endJumps.add(chunk.emit(OpCode.JUMP, 0, b.line()));
            chunk.patchJump(jumpFalse, chunk.currentIp());
        }
        for (Stmt st : s.elseBody()) {
            compileStmt(st);
        }
        int endIp = chunk.currentIp();
        for (int j : endJumps) {
            chunk.patchJump(j, endIp);
        }
    }

    private void compileWhile(Stmt.While s) {
        int startIp = chunk.currentIp();
        compileExpr(s.condition());
        int exitJump = chunk.emit(OpCode.JUMP_IF_FALSE, 0, s.line());

        LoopContext ctx = new LoopContext(startIp, false);
        loops.push(ctx);
        for (Stmt st : s.body()) {
            compileStmt(st);
        }
        loops.pop();

        chunk.emit(OpCode.JUMP, startIp, s.line());
        int endIp = chunk.currentIp();
        chunk.patchJump(exitJump, endIp);
        for (int bj : ctx.breakJumps) {
            chunk.patchJump(bj, endIp);
        }
    }

    private void compileFor(Stmt.For s) {
        compileExpr(s.iterable());
        chunk.emit(OpCode.GET_ITER, s.line());

        int loopStart = chunk.currentIp();
        int exitJump = chunk.emit(OpCode.FOR_ITER, 0, s.line());
        compileAssignTargets(s.targets(), s.line());

        LoopContext ctx = new LoopContext(loopStart, true);
        loops.push(ctx);
        for (Stmt st : s.body()) {
            compileStmt(st);
        }
        loops.pop();

        chunk.emit(OpCode.JUMP, loopStart, s.line());
        int endIp = chunk.currentIp();
        chunk.patchJump(exitJump, endIp);
        for (int bj : ctx.breakJumps) {
            chunk.patchJump(bj, endIp);
        }
    }

    private void compileTry(Stmt.TryExcept s) {
        if (!s.exceptBody().isEmpty()) {
            int pushHandler = chunk.emit(OpCode.PUSH_HANDLER, 0, s.line());
            for (Stmt st : s.tryBody()) {
                compileStmt(st);
            }
            chunk.emit(OpCode.POP_HANDLER, s.line());
            int skipExcept = chunk.emit(OpCode.JUMP, 0, s.line());

            int catchIp = chunk.currentIp();
            chunk.patchJump(pushHandler, catchIp);
            if (s.exceptVar() != null) {
                chunk.emit(OpCode.LOAD_EXCEPTION, s.line());
                chunk.emit(OpCode.STORE_NAME, chunk.addConst(s.exceptVar()), s.line());
            }
            for (Stmt st : s.exceptBody()) {
                compileStmt(st);
            }
            chunk.patchJump(skipExcept, chunk.currentIp());
        } else {
            for (Stmt st : s.tryBody()) {
                compileStmt(st);
            }
        }
        for (Stmt st : s.finallyBody()) {
            compileStmt(st);
        }
    }

    private void compileFunctionCreation(String name, List<Param> params, List<Stmt> body, int line) {
        List<String> paramNames = new ArrayList<>();
        int defaultCount = 0;
        for (Param p : params) {
            paramNames.add(p.name());
            if (p.defaultValue() != null) {
                compileExpr(p.defaultValue());
                defaultCount++;
            }
        }
        PyChunk fnChunk = compileStmts(name, body, true);
        int tmplIdx = chunk.addConst(new PyChunk.FunctionTemplate(name, paramNames, defaultCount, fnChunk));
        chunk.emit(OpCode.MAKE_FUNCTION, tmplIdx, line);
    }

    // ==================== EXPRESSIONS ====================

    private void compileExpr(Expr expr) {
        switch (expr) {
            case Expr.Literal e -> chunk.emit(OpCode.PUSH_CONST, chunk.addConst(e.value()), e.line());
            case Expr.Ident e -> chunk.emit(OpCode.LOAD_NAME, chunk.addConst(e.name()), e.line());
            case Expr.FString e -> {
                if (e.parts().isEmpty()) {
                    chunk.emit(OpCode.PUSH_CONST, chunk.addConst(""), e.line());
                    return;
                }
                for (FStringPart part : e.parts()) {
                    if (part.isExpr()) {
                        compileExpr(part.expr());
                        int specIdx = part.formatSpec() != null ? chunk.addConst(part.formatSpec()) : -1;
                        chunk.emit(OpCode.FORMAT_VALUE, specIdx, e.line());
                    } else {
                        chunk.emit(OpCode.PUSH_CONST, chunk.addConst(part.text()), e.line());
                    }
                }
                chunk.emit(OpCode.JOIN_STRINGS, e.parts().size(), e.line());
            }
            case Expr.Unary e -> {
                compileExpr(e.right());
                OpCode op = switch (e.op()) {
                    case MINUS -> OpCode.NEG;
                    case PLUS -> OpCode.POS;
                    case NOT -> OpCode.NOT;
                    default -> throw new PyError("SyntaxError", "Operador unario invalido", e.line());
                };
                chunk.emit(op, e.line());
            }
            case Expr.Binary e -> {
                compileExpr(e.left());
                compileExpr(e.right());
                OpCode op = switch (e.op()) {
                    case PLUS -> OpCode.ADD;
                    case MINUS -> OpCode.SUB;
                    case STAR -> OpCode.MUL;
                    case SLASH -> OpCode.DIV;
                    case DOUBLE_SLASH -> OpCode.FLOOR_DIV;
                    case PERCENT -> OpCode.MOD;
                    case DOUBLE_STAR -> OpCode.POW;
                    default -> throw new PyError("SyntaxError", "Operador binario invalido", e.line());
                };
                chunk.emit(op, e.line());
            }
            case Expr.BoolOp e -> {
                compileExpr(e.left());
                OpCode jmpOp = e.op() == TokenType.AND ? OpCode.JUMP_IF_FALSE_OR_POP : OpCode.JUMP_IF_TRUE_OR_POP;
                int jump = chunk.emit(jmpOp, 0, e.line());
                compileExpr(e.right());
                chunk.patchJump(jump, chunk.currentIp());
            }
            case Expr.Compare e -> compileCompare(e);
            case Expr.GetAttr e -> {
                compileExpr(e.object());
                chunk.emit(OpCode.GET_ATTR, chunk.addConst(e.attr()), e.line());
            }
            case Expr.GetIndex e -> {
                compileExpr(e.object());
                compileExpr(e.index());
                chunk.emit(OpCode.GET_INDEX, e.line());
            }
            case Expr.Slice e -> {
                compileExpr(e.object());
                emitOrNull(e.start(), e.line());
                emitOrNull(e.end(), e.line());
                emitOrNull(e.step(), e.line());
                chunk.emit(OpCode.BUILD_SLICE, e.line());
            }
            case Expr.ListExpr e -> {
                for (Expr el : e.elements()) compileExpr(el);
                chunk.emit(OpCode.BUILD_LIST, e.elements().size(), e.line());
            }
            case Expr.TupleExpr e -> {
                for (Expr el : e.elements()) compileExpr(el);
                chunk.emit(OpCode.BUILD_TUPLE, e.elements().size(), e.line());
            }
            case Expr.DictExpr e -> {
                for (DictEntry entry : e.entries()) {
                    compileExpr(entry.key());
                    compileExpr(entry.value());
                }
                chunk.emit(OpCode.BUILD_DICT, e.entries().size(), e.line());
            }
            case Expr.Call e -> {
                compileExpr(e.callee());
                for (Expr arg : e.posArgs()) {
                    compileExpr(arg);
                }
                for (KwArg kw : e.kwArgs()) {
                    chunk.emit(OpCode.PUSH_CONST, chunk.addConst(kw.name()), e.line());
                    compileExpr(kw.value());
                }
                int packed = (e.posArgs().size() << 16) | (e.kwArgs().size() & 0xFFFF);
                chunk.emit(OpCode.CALL, packed, e.line());
            }
            case Expr.Ternary e -> {
                compileExpr(e.condition());
                int jumpFalse = chunk.emit(OpCode.JUMP_IF_FALSE, 0, e.line());
                compileExpr(e.trueExpr());
                int jumpEnd = chunk.emit(OpCode.JUMP, 0, e.line());
                chunk.patchJump(jumpFalse, chunk.currentIp());
                compileExpr(e.falseExpr());
                chunk.patchJump(jumpEnd, chunk.currentIp());
            }
            case Expr.Lambda e -> compileFunctionCreation("<lambda>", e.params(), List.of(new Stmt.Return(e.body(), e.line())), e.line());
            case Expr.ListComp e -> {
                chunk.emit(OpCode.BUILD_LIST, 0, e.line());
                compileExpr(e.iterable());
                chunk.emit(OpCode.GET_ITER, e.line());
                int loopStart = chunk.currentIp();
                int exitJump = chunk.emit(OpCode.FOR_ITER, 0, e.line());
                compileAssignTargets(e.targets(), e.line());
                int skipJump = -1;
                if (e.condition() != null) {
                    compileExpr(e.condition());
                    skipJump = chunk.emit(OpCode.JUMP_IF_FALSE, 0, e.line());
                }
                compileExpr(e.element());
                chunk.emit(OpCode.LIST_APPEND, 1, e.line()); // stack: [list, iter, elem]
                if (skipJump >= 0) {
                    chunk.patchJump(skipJump, chunk.currentIp());
                }
                chunk.emit(OpCode.JUMP, loopStart, e.line());
                chunk.patchJump(exitJump, chunk.currentIp());
            }
        }
    }

    private void compileCompare(Expr.Compare e) {
        if (e.ops().size() == 1) {
            compileExpr(e.left());
            compileExpr(e.comparators().get(0));
            chunk.emit(compToOpCode(e.ops().get(0)), e.line());
            return;
        }
        // Chained comparison: a < b < c -> (a < b) and (b < c)
        List<Integer> failJumps = new ArrayList<>();
        compileExpr(e.left());
        for (int i = 0; i < e.ops().size(); i++) {
            boolean last = (i == e.ops().size() - 1);
            compileExpr(e.comparators().get(i));
            if (!last) {
                // Save comparator in temp hidden var to avoid double evaluation
                String tmp = "$cmp_" + i + "_" + e.line();
                chunk.emit(OpCode.DUP, e.line());
                chunk.emit(OpCode.STORE_NAME, chunk.addConst(tmp), e.line());
                chunk.emit(compToOpCode(e.ops().get(i)), e.line());
                failJumps.add(chunk.emit(OpCode.JUMP_IF_FALSE, 0, e.line()));
                chunk.emit(OpCode.LOAD_NAME, chunk.addConst(tmp), e.line());
            } else {
                chunk.emit(compToOpCode(e.ops().get(i)), e.line());
            }
        }
        int endJump = chunk.emit(OpCode.JUMP, 0, e.line());
        int failIp = chunk.currentIp();
        for (int j : failJumps) chunk.patchJump(j, failIp);
        chunk.emit(OpCode.PUSH_CONST, chunk.addConst(Boolean.FALSE), e.line());
        chunk.patchJump(endJump, chunk.currentIp());
    }

    private OpCode compToOpCode(CompOp op) {
        return switch (op) {
            case EQ -> OpCode.CMP_EQ;
            case NEQ -> OpCode.CMP_NEQ;
            case LT -> OpCode.CMP_LT;
            case LTE -> OpCode.CMP_LTE;
            case GT -> OpCode.CMP_GT;
            case GTE -> OpCode.CMP_GTE;
            case IN -> OpCode.CMP_IN;
            case NOT_IN -> OpCode.CMP_NOT_IN;
            case IS -> OpCode.CMP_IS;
            case IS_NOT -> OpCode.CMP_IS_NOT;
        };
    }

    private void emitOrNull(Expr e, int line) {
        if (e != null) {
            compileExpr(e);
        } else {
            chunk.emit(OpCode.PUSH_CONST, chunk.addConst(null), line);
        }
    }
}
