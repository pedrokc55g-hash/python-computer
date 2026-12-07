package com.pythoncomputer.lang;

import com.pythoncomputer.lang.PyAst.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight static analyzer for the in-game IDE.
 * Reports syntax errors (including empty conditions like `if ():`) and
 * unused-variable warnings with exact line/column spans for VS Code-style underlines.
 */
public final class PyDiagnostics {
    public enum Severity { ERROR, WARNING }

    public record Diagnostic(
            Severity severity,
            int line,      // 1-based
            int startCol,  // 0-based
            int endCol,    // 0-based (exclusive)
            String message
    ) {}

    private PyDiagnostics() {}

    public static List<Diagnostic> analyze(String source) {
        List<Diagnostic> out = new ArrayList<>();
        if (source == null || source.isBlank()) {
            return out;
        }
        String norm = source.replace("\r\n", "\n").replace("\r", "\n");
        String[] lines = norm.split("\n", -1);

        // Quick check for empty condition in `if ():`, `elif ():`, `while ():`
        // (Note: `()` parses as an empty TupleExpr in Python, so we catch it explicitly too)
        List<Stmt> ast;
        try {
            ast = PyParser.parse(norm);
        } catch (PyError err) {
            int errLine = err.getLine() > 0 ? err.getLine() : 1;
            int lineLen = (errLine - 1 < lines.length) ? Math.max(1, lines[errLine - 1].length()) : 1;
            int startCol = 0;
            if (errLine - 1 < lines.length) {
                String l = lines[errLine - 1];
                while (startCol < l.length() && (l.charAt(startCol) == ' ' || l.charAt(startCol) == '\t')) {
                    startCol++;
                }
                if (startCol >= lineLen) startCol = 0;
            }
            out.add(new Diagnostic(Severity.ERROR, errLine, startCol, lineLen, err.getMessage()));
            return out;
        } catch (Exception ex) {
            out.add(new Diagnostic(Severity.ERROR, 1, 0, Math.max(1, lines[0].length()),
                    ex.getMessage() != null ? ex.getMessage() : "Erro de sintaxe"));
            return out;
        }

        // Check AST for empty conditions like `if ():` or `while ():`
        checkEmptyConditions(ast, lines, out);

        // Check unused variables (assigned but never read and not exported in __all__)
        checkUnusedVariables(ast, lines, out);

        return out;
    }

    private static void checkEmptyConditions(List<Stmt> stmts, String[] lines, List<Diagnostic> out) {
        for (Stmt s : stmts) {
            switch (s) {
                case Stmt.If ifStmt -> {
                    for (Branch b : ifStmt.branches()) {
                        if (isEmptyConditionExpr(b.condition())) {
                            addLineDiagnostic(out, Severity.ERROR, b.line(), lines,
                                    "Condicao vazia: informe uma expressao para verificar");
                        }
                        checkEmptyConditions(b.body(), lines, out);
                    }
                    checkEmptyConditions(ifStmt.elseBody(), lines, out);
                }
                case Stmt.While w -> {
                    if (isEmptyConditionExpr(w.condition())) {
                        addLineDiagnostic(out, Severity.ERROR, w.line(), lines,
                                "Condicao vazia no 'while'");
                    }
                    checkEmptyConditions(w.body(), lines, out);
                }
                case Stmt.For f -> checkEmptyConditions(f.body(), lines, out);
                case Stmt.Def d -> checkEmptyConditions(d.body(), lines, out);
                case Stmt.ClassDef c -> checkEmptyConditions(c.body(), lines, out);
                case Stmt.TryExcept t -> {
                    checkEmptyConditions(t.tryBody(), lines, out);
                    checkEmptyConditions(t.exceptBody(), lines, out);
                    checkEmptyConditions(t.finallyBody(), lines, out);
                }
                default -> {}
            }
        }
    }

    private static boolean isEmptyConditionExpr(Expr e) {
        return e instanceof Expr.TupleExpr t && t.elements().isEmpty();
    }

    private static void addLineDiagnostic(List<Diagnostic> out, Severity sev, int line1, String[] lines, String msg) {
        int idx = Math.max(0, Math.min(line1 - 1, lines.length - 1));
        String l = lines[idx];
        int start = 0;
        while (start < l.length() && (l.charAt(start) == ' ' || l.charAt(start) == '\t')) start++;
        int end = Math.max(start + 1, l.length());
        out.add(new Diagnostic(sev, line1, start, end, msg));
    }

    private static void checkUnusedVariables(List<Stmt> ast, String[] lines, List<Diagnostic> out) {
        // Track module-level assignments and all identifier reads
        Map<String, Integer> moduleAssigned = new LinkedHashMap<>();
        Set<String> moduleReads = new HashSet<>();
        Set<String> exportedNames = new HashSet<>();

        collectScope(ast, moduleAssigned, moduleReads, exportedNames, true, lines, out);

        for (Map.Entry<String, Integer> entry : moduleAssigned.entrySet()) {
            String name = entry.getKey();
            int line = entry.getValue();
            if (name.startsWith("_") || exportedNames.contains(name) || moduleReads.contains(name)) {
                continue;
            }
            addVarWarning(out, name, line, lines);
        }
    }

    private static void collectScope(List<Stmt> stmts,
                                     Map<String, Integer> assigned,
                                     Set<String> reads,
                                     Set<String> exported,
                                     boolean isModuleScope,
                                     String[] lines,
                                     List<Diagnostic> out) {
        for (Stmt s : stmts) {
            switch (s) {
                case Stmt.Assign a -> {
                    collectExprReads(a.value(), reads);
                    for (AssignTarget t : a.targets()) {
                        if (t instanceof AssignTarget.Var v) {
                            if (isModuleScope && "__all__".equals(v.name()) && a.value() instanceof Expr.ListExpr list) {
                                for (Expr el : list.elements()) {
                                    if (el instanceof Expr.Literal lit && lit.value() instanceof String str) {
                                        exported.add(str);
                                    }
                                }
                            } else {
                                assigned.putIfAbsent(v.name(), v.line());
                            }
                        } else if (t instanceof AssignTarget.Attr attr) {
                            collectExprReads(attr.object(), reads);
                        } else if (t instanceof AssignTarget.Index idx) {
                            collectExprReads(idx.object(), reads);
                            collectExprReads(idx.index(), reads);
                        }
                    }
                }
                case Stmt.AugAssign aa -> {
                    collectExprReads(aa.value(), reads);
                    if (aa.target() instanceof AssignTarget.Var v) {
                        reads.add(v.name());
                    } else if (aa.target() instanceof AssignTarget.Attr attr) {
                        collectExprReads(attr.object(), reads);
                    } else if (aa.target() instanceof AssignTarget.Index idx) {
                        collectExprReads(idx.object(), reads);
                        collectExprReads(idx.index(), reads);
                    }
                }
                case Stmt.ExprStmt e -> collectExprReads(e.expr(), reads);
                case Stmt.Return r -> {
                    if (r.value() != null) collectExprReads(r.value(), reads);
                }
                case Stmt.Raise r -> {
                    if (r.value() != null) collectExprReads(r.value(), reads);
                }
                case Stmt.If ifStmt -> {
                    for (Branch b : ifStmt.branches()) {
                        collectExprReads(b.condition(), reads);
                        collectScope(b.body(), assigned, reads, exported, isModuleScope, lines, out);
                    }
                    collectScope(ifStmt.elseBody(), assigned, reads, exported, isModuleScope, lines, out);
                }
                case Stmt.While w -> {
                    collectExprReads(w.condition(), reads);
                    collectScope(w.body(), assigned, reads, exported, isModuleScope, lines, out);
                }
                case Stmt.For f -> {
                    collectExprReads(f.iterable(), reads);
                    for (AssignTarget t : f.targets()) {
                        if (t instanceof AssignTarget.Var v) {
                            assigned.putIfAbsent(v.name(), v.line());
                        }
                    }
                    collectScope(f.body(), assigned, reads, exported, isModuleScope, lines, out);
                }
                case Stmt.TryExcept t -> {
                    collectScope(t.tryBody(), assigned, reads, exported, isModuleScope, lines, out);
                    collectScope(t.exceptBody(), assigned, reads, exported, isModuleScope, lines, out);
                    collectScope(t.finallyBody(), assigned, reads, exported, isModuleScope, lines, out);
                }
                case Stmt.Def d -> {
                    for (Param p : d.params()) {
                        if (p.defaultValue() != null) collectExprReads(p.defaultValue(), reads);
                    }
                    // Analyze function local scope independently
                    Map<String, Integer> fnAssigned = new LinkedHashMap<>();
                    Set<String> fnReads = new HashSet<>();
                    Set<String> fnGlobals = new HashSet<>();
                    collectFuncGlobals(d.body(), fnGlobals);
                    collectScope(d.body(), fnAssigned, fnReads, new HashSet<>(), false, lines, out);
                    reads.addAll(fnReads);
                    for (Map.Entry<String, Integer> e : fnAssigned.entrySet()) {
                        String name = e.getKey();
                        if (!name.startsWith("_") && !fnGlobals.contains(name) && !fnReads.contains(name)) {
                            addVarWarning(out, name, e.getValue(), lines);
                        }
                    }
                }
                case Stmt.ClassDef c -> {
                    // Class methods and body
                    for (Stmt cs : c.body()) {
                        if (cs instanceof Stmt.Def m) {
                            collectScope(List.of(m), assigned, reads, exported, false, lines, out);
                        }
                    }
                }
                default -> {}
            }
        }
    }

    private static void collectFuncGlobals(List<Stmt> stmts, Set<String> globals) {
        for (Stmt s : stmts) {
            if (s instanceof Stmt.Global g) {
                globals.addAll(g.names());
            } else if (s instanceof Stmt.If i) {
                for (Branch b : i.branches()) collectFuncGlobals(b.body(), globals);
                collectFuncGlobals(i.elseBody(), globals);
            } else if (s instanceof Stmt.While w) {
                collectFuncGlobals(w.body(), globals);
            } else if (s instanceof Stmt.For f) {
                collectFuncGlobals(f.body(), globals);
            }
        }
    }

    private static void collectExprReads(Expr expr, Set<String> reads) {
        if (expr == null) return;
        switch (expr) {
            case Expr.Ident id -> reads.add(id.name());
            case Expr.Literal ignored -> {}
            case Expr.FString fs -> {
                for (FStringPart p : fs.parts()) {
                    if (p.isExpr()) collectExprReads(p.expr(), reads);
                }
            }
            case Expr.Unary u -> collectExprReads(u.right(), reads);
            case Expr.Binary b -> {
                collectExprReads(b.left(), reads);
                collectExprReads(b.right(), reads);
            }
            case Expr.BoolOp bo -> {
                collectExprReads(bo.left(), reads);
                collectExprReads(bo.right(), reads);
            }
            case Expr.Compare c -> {
                collectExprReads(c.left(), reads);
                for (Expr comp : c.comparators()) collectExprReads(comp, reads);
            }
            case Expr.Call call -> {
                collectExprReads(call.callee(), reads);
                for (Expr a : call.posArgs()) collectExprReads(a, reads);
                for (KwArg kw : call.kwArgs()) collectExprReads(kw.value(), reads);
            }
            case Expr.GetAttr ga -> collectExprReads(ga.object(), reads);
            case Expr.GetIndex gi -> {
                collectExprReads(gi.object(), reads);
                collectExprReads(gi.index(), reads);
            }
            case Expr.Slice sl -> {
                collectExprReads(sl.object(), reads);
                collectExprReads(sl.start(), reads);
                collectExprReads(sl.end(), reads);
                collectExprReads(sl.step(), reads);
            }
            case Expr.ListExpr l -> {
                for (Expr el : l.elements()) collectExprReads(el, reads);
            }
            case Expr.TupleExpr t -> {
                for (Expr el : t.elements()) collectExprReads(el, reads);
            }
            case Expr.DictExpr d -> {
                for (DictEntry en : d.entries()) {
                    collectExprReads(en.key(), reads);
                    collectExprReads(en.value(), reads);
                }
            }
            case Expr.Ternary ter -> {
                collectExprReads(ter.trueExpr(), reads);
                collectExprReads(ter.condition(), reads);
                collectExprReads(ter.falseExpr(), reads);
            }
            case Expr.Lambda lam -> collectExprReads(lam.body(), reads);
            case Expr.ListComp lc -> {
                collectExprReads(lc.element(), reads);
                collectExprReads(lc.iterable(), reads);
                collectExprReads(lc.condition(), reads);
            }
        }
    }

    private static void addVarWarning(List<Diagnostic> out, String varName, int line1, String[] lines) {
        int idx = Math.max(0, Math.min(line1 - 1, lines.length - 1));
        String l = lines[idx];
        int col = findIdentifierInLine(l, varName);
        int end = col >= 0 ? col + varName.length() : Math.max(1, l.length());
        int start = Math.max(0, col);
        out.add(new Diagnostic(Severity.WARNING, line1, start, end,
                "Variavel '" + varName + "' atribuida, mas nao utilizada"));
    }

    private static int findIdentifierInLine(String line, String ident) {
        int from = 0;
        while (from <= line.length() - ident.length()) {
            int pos = line.indexOf(ident, from);
            if (pos < 0) return -1;
            boolean leftOk = pos == 0 || !(Character.isLetterOrDigit(line.charAt(pos - 1)) || line.charAt(pos - 1) == '_');
            int end = pos + ident.length();
            boolean rightOk = end == line.length() || !(Character.isLetterOrDigit(line.charAt(end)) || line.charAt(end) == '_');
            if (leftOk && rightOk) return pos;
            from = pos + 1;
        }
        return -1;
    }
}
