package com.pythoncomputer.lang;

import com.pythoncomputer.lang.PyValue.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PyVm {
    public enum State {
        IDLE, RUNNING, FINISHED, ERROR, STOPPED
    }

    private static final int MAX_CALL_DEPTH = 64;
    private static final int MAX_STACK_SIZE = 4096;

    private static final class Frame {
        final PyChunk chunk;
        final Map<String, PyValue> locals;
        final Map<String, PyValue> globals;
        final Set<String> globalNames = new HashSet<>();
        final Deque<Integer> exceptionHandlers = new ArrayDeque<>();
        final int stackBase;
        final PyValue returnOverride; // used for class __init__
        int ip = 0;

        Frame(PyChunk chunk, Map<String, PyValue> locals, Map<String, PyValue> globals, int stackBase, PyValue returnOverride) {
            this.chunk = chunk;
            this.locals = locals;
            this.globals = globals;
            this.stackBase = stackBase;
            this.returnOverride = returnOverride;
        }
    }

    private final PyHost host;
    private final Map<String, PyValue> builtins;
    private final Map<String, PyModule> moduleCache = new HashMap<>();
    private final Map<String, PyValue> rootGlobals = new LinkedHashMap<>();
    private final List<PyValue> stack = new ArrayList<>(256);
    private final Deque<Frame> frames = new ArrayDeque<>();

    private State state = State.IDLE;
    private int sleepTicks = 0;
    private PyValue pendingResumeValue = null;
    private String lastError = null;
    private int lastErrorLine = -1;
    private String activeExceptionMsg = "";

    public PyVm(PyHost host) {
        this.host = host;
        this.builtins = PyStdLib.createBuiltins(host);
        this.moduleCache.putAll(PyStdLib.createStdModules(host));
        Map<String, PyModule> extra = host.getExtraModules();
        if (extra != null) {
            this.moduleCache.putAll(extra);
        }
    }

    public void start(String fileName, String source) {
        reset();
        try {
            PyChunk mainChunk = PyCompiler.compile(fileName, source);
            frames.push(new Frame(mainChunk, rootGlobals, rootGlobals, 0, null));
            state = State.RUNNING;
        } catch (PyError err) {
            fail(err);
        } catch (Exception ex) {
            fail(new PyError("SyntaxError", ex.getMessage() != null ? ex.getMessage() : ex.toString()));
        }
    }

    public void stop() {
        frames.clear();
        stack.clear();
        sleepTicks = 0;
        pendingResumeValue = null;
        state = State.STOPPED;
    }

    private void reset() {
        frames.clear();
        stack.clear();
        rootGlobals.clear();
        sleepTicks = 0;
        pendingResumeValue = null;
        lastError = null;
        lastErrorLine = -1;
        activeExceptionMsg = "";
        state = State.IDLE;
    }

    public State getState() { return state; }
    public String getLastError() { return lastError; }
    public int getLastErrorLine() { return lastErrorLine; }
    public PyHost getHost() { return host; }

    public State tick(int maxInstructions) {
        if (state != State.RUNNING) {
            return state;
        }

        if (sleepTicks > 0) {
            sleepTicks--;
            if (sleepTicks > 0) {
                return State.RUNNING;
            }
            if (pendingResumeValue != null) {
                push(pendingResumeValue);
                pendingResumeValue = null;
            }
        }

        int budget = Math.max(1, maxInstructions);
        int executed = 0;

        while (executed < budget && state == State.RUNNING && !frames.isEmpty()) {
            Frame frame = frames.peek();
            if (frame.ip >= frame.chunk.code.size()) {
                frames.pop();
                if (frames.isEmpty()) {
                    state = State.FINISHED;
                }
                continue;
            }

            PyChunk.Instruction ins = frame.chunk.code.get(frame.ip++);
            executed++;

            try {
                boolean yielded = executeInstruction(frame, ins);
                if (yielded) {
                    return State.RUNNING;
                }
            } catch (PyError err) {
                PyError located = err.withLineIfMissing(ins.line());
                if (!handleException(located)) {
                    fail(located);
                    return State.ERROR;
                }
            } catch (Exception ex) {
                PyError wrapped = new PyError("RuntimeError", ex.getMessage() != null ? ex.getMessage() : ex.toString(), ins.line());
                if (!handleException(wrapped)) {
                    fail(wrapped);
                    return State.ERROR;
                }
            }
        }

        if (frames.isEmpty() && state == State.RUNNING) {
            state = State.FINISHED;
        }
        return state;
    }

    private boolean handleException(PyError err) {
        while (!frames.isEmpty()) {
            Frame f = frames.peek();
            if (!f.exceptionHandlers.isEmpty()) {
                int catchIp = f.exceptionHandlers.pop();
                activeExceptionMsg = err.getErrorType() + ": " + err.getMessage();
                while (stack.size() > f.stackBase) {
                    stack.remove(stack.size() - 1);
                }
                f.ip = catchIp;
                return true;
            }
            frames.pop();
        }
        return false;
    }

    private void fail(PyError err) {
        this.state = State.ERROR;
        this.lastError = err.format();
        this.lastErrorLine = err.getLine();
        frames.clear();
        stack.clear();
        host.print("[ERRO] " + err.format());
    }

    private boolean executeInstruction(Frame frame, PyChunk.Instruction ins) {
        int opnd = ins.operand();
        switch (ins.op()) {
            case PUSH_CONST -> push(toPyConst(frame.chunk.constants.get(opnd)));
            case POP -> pop();
            case DUP -> push(peek());

            case DECLARE_GLOBAL -> frame.globalNames.add((String) frame.chunk.constants.get(opnd));

            case LOAD_NAME -> {
                String name = (String) frame.chunk.constants.get(opnd);
                PyValue val = resolveName(frame, name);
                if (val == null) {
                    throw new PyError("NameError", "Nome '" + name + "' nao definido", ins.line());
                }
                push(val);
            }

            case STORE_NAME -> {
                String name = (String) frame.chunk.constants.get(opnd);
                PyValue val = pop();
                if (frame.globalNames.contains(name)) {
                    frame.globals.put(name, val);
                } else {
                    frame.locals.put(name, val);
                }
            }

            case DELETE_NAME -> {
                String name = (String) frame.chunk.constants.get(opnd);
                if (frame.locals.remove(name) == null && frame.globals.remove(name) == null) {
                    throw new PyError("NameError", "Nome '" + name + "' nao definido", ins.line());
                }
            }

            case GET_ATTR -> {
                String attr = (String) frame.chunk.constants.get(opnd);
                PyValue obj = pop();
                push(obj.getAttr(attr));
            }

            case SET_ATTR -> {
                String attr = (String) frame.chunk.constants.get(opnd);
                PyValue obj = pop();
                PyValue val = pop();
                obj.setAttr(attr, val);
            }

            case GET_INDEX -> {
                PyValue idx = pop();
                PyValue obj = pop();
                push(getIndex(obj, idx));
            }

            case SET_INDEX -> {
                PyValue idx = pop();
                PyValue obj = pop();
                PyValue val = pop();
                setIndex(obj, idx, val);
            }

            case DELETE_INDEX -> {
                PyValue idx = pop();
                PyValue obj = pop();
                deleteIndex(obj, idx);
            }

            case BUILD_SLICE -> {
                PyValue step = pop();
                PyValue end = pop();
                PyValue start = pop();
                PyValue obj = pop();
                push(applySlice(obj, start, end, step));
            }

            case ADD -> { PyValue b = pop(); PyValue a = pop(); push(add(a, b)); }
            case SUB -> { PyValue b = pop(); PyValue a = pop(); push(sub(a, b)); }
            case MUL -> { PyValue b = pop(); PyValue a = pop(); push(mul(a, b)); }
            case DIV -> { PyValue b = pop(); PyValue a = pop(); push(div(a, b)); }
            case FLOOR_DIV -> { PyValue b = pop(); PyValue a = pop(); push(floorDiv(a, b)); }
            case MOD -> { PyValue b = pop(); PyValue a = pop(); push(mod(a, b)); }
            case POW -> { PyValue b = pop(); PyValue a = pop(); push(pow(a, b)); }
            case NEG -> {
                PyValue a = pop();
                if (a instanceof PyInt i) push(new PyInt(-i.value));
                else if (a instanceof PyFloat f) push(new PyFloat(-f.value));
                else if (a instanceof PyBool b) push(new PyInt(b.value ? -1L : 0L));
                else throw new PyError("TypeError", "Operador '-' invalido para " + a.typeName());
            }
            case POS -> {
                PyValue a = pop();
                if (a instanceof PyInt || a instanceof PyFloat) push(a);
                else if (a instanceof PyBool b) push(new PyInt(b.value ? 1L : 0L));
                else throw new PyError("TypeError", "Operador '+' invalido para " + a.typeName());
            }
            case NOT -> push(PyBool.of(!pop().isTruthy()));

            case CMP_EQ -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(a.pyEquals(b))); }
            case CMP_NEQ -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(!a.pyEquals(b))); }
            case CMP_LT -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(compareValues(a, b) < 0)); }
            case CMP_LTE -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(compareValues(a, b) <= 0)); }
            case CMP_GT -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(compareValues(a, b) > 0)); }
            case CMP_GTE -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(compareValues(a, b) >= 0)); }
            case CMP_IN -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(contains(b, a))); }
            case CMP_NOT_IN -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(!contains(b, a))); }
            case CMP_IS -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(isSame(a, b))); }
            case CMP_IS_NOT -> { PyValue b = pop(); PyValue a = pop(); push(PyBool.of(!isSame(a, b))); }

            case JUMP -> frame.ip = opnd;
            case JUMP_IF_FALSE -> {
                if (!pop().isTruthy()) frame.ip = opnd;
            }
            case JUMP_IF_FALSE_OR_POP -> {
                if (!peek().isTruthy()) frame.ip = opnd;
                else pop();
            }
            case JUMP_IF_TRUE_OR_POP -> {
                if (peek().isTruthy()) frame.ip = opnd;
                else pop();
            }

            case GET_ITER -> push(pop().iterate());
            case FOR_ITER -> {
                PyIterator it = (PyIterator) peek();
                if (it.hasNext()) {
                    push(it.next());
                } else {
                    pop();
                    frame.ip = opnd;
                }
            }

            case BUILD_LIST -> {
                List<PyValue> list = popList(opnd);
                push(new PyList(list));
            }
            case BUILD_TUPLE -> {
                List<PyValue> list = popList(opnd);
                push(new PyTuple(list));
            }
            case BUILD_DICT -> {
                PyDict dict = new PyDict();
                List<PyValue> flat = popList(opnd * 2);
                for (int i = 0; i < flat.size(); i += 2) {
                    dict.put(flat.get(i), flat.get(i + 1));
                }
                push(dict);
            }
            case LIST_APPEND -> {
                PyValue elem = pop();
                PyList list = (PyList) stack.get(stack.size() - 1 - opnd);
                list.items.add(elem);
            }
            case UNPACK_SEQ -> {
                PyValue seq = pop();
                List<PyValue> items = new ArrayList<>();
                PyIterator it = seq.iterate();
                while (it.hasNext()) items.add(it.next());
                if (items.size() != opnd) {
                    throw new PyError("ValueError", "Esperado " + opnd + " valores para desempacotar, recebido " + items.size());
                }
                for (int i = items.size() - 1; i >= 0; i--) {
                    push(items.get(i));
                }
            }
            case FORMAT_VALUE -> {
                PyValue val = pop();
                String spec = opnd >= 0 ? (String) frame.chunk.constants.get(opnd) : null;
                push(new PyString(formatValue(val, spec)));
            }
            case JOIN_STRINGS -> {
                List<PyValue> parts = popList(opnd);
                StringBuilder sb = new StringBuilder();
                for (PyValue p : parts) sb.append(p.toDisplayString());
                push(new PyString(sb.toString()));
            }

            case MAKE_FUNCTION -> {
                PyChunk.FunctionTemplate tmpl = (PyChunk.FunctionTemplate) frame.chunk.constants.get(opnd);
                List<PyValue> defaults = popList(tmpl.defaultCount());
                push(new PyFunction(tmpl.name(), tmpl.params(), defaults, tmpl.chunk(), frame.globals));
            }

            case MAKE_CLASS -> {
                PyChunk.ClassTemplate tmpl = (PyChunk.ClassTemplate) frame.chunk.constants.get(opnd);
                Map<String, PyValue> classMembers = new LinkedHashMap<>();
                runSubChunk(tmpl.bodyChunk(), classMembers, frame.globals);
                push(new PyClass(tmpl.name(), classMembers));
            }

            case CALL -> {
                int posCount = (opnd >>> 16) & 0xFFFF;
                int kwCount = opnd & 0xFFFF;
                Map<String, PyValue> kwArgs = new LinkedHashMap<>();
                List<PyValue> kwFlat = popList(kwCount * 2);
                for (int i = 0; i < kwFlat.size(); i += 2) {
                    kwArgs.put(((PyString) kwFlat.get(i)).value, kwFlat.get(i + 1));
                }
                List<PyValue> posArgs = popList(posCount);
                PyValue callee = pop();
                return invokeCallable(callee, posArgs, kwArgs, ins.line());
            }

            case RETURN -> {
                PyValue ret = pop();
                Frame finished = frames.pop();
                while (stack.size() > finished.stackBase) {
                    stack.remove(stack.size() - 1);
                }
                if (frames.isEmpty()) {
                    state = State.FINISHED;
                } else {
                    push(finished.returnOverride != null ? finished.returnOverride : ret);
                }
            }

            case IMPORT_MODULE -> {
                String modName = (String) frame.chunk.constants.get(opnd);
                push(loadModule(modName, ins.line()));
            }

            case IMPORT_FROM -> {
                String item = (String) frame.chunk.constants.get(opnd);
                PyModule mod = (PyModule) peek();
                if ("*".equals(item)) {
                    for (Map.Entry<String, PyValue> e : mod.members.entrySet()) {
                        if (!e.getKey().startsWith("_")) {
                            frame.locals.put(e.getKey(), e.getValue());
                        }
                    }
                    push(PyNone.INSTANCE);
                } else {
                    push(mod.getAttr(item));
                }
            }

            case PUSH_HANDLER -> frame.exceptionHandlers.push(opnd);
            case POP_HANDLER -> {
                if (!frame.exceptionHandlers.isEmpty()) frame.exceptionHandlers.pop();
            }
            case LOAD_EXCEPTION -> push(new PyString(activeExceptionMsg));
            case RAISE -> {
                PyValue v = pop();
                throw new PyError("RuntimeError", v.toDisplayString(), ins.line());
            }
        }
        return false;
    }

    private boolean invokeCallable(PyValue callee, List<PyValue> posArgs, Map<String, PyValue> kwArgs, int line) {
        if (callee instanceof PyBoundMethod bm) {
            List<PyValue> boundArgs = new ArrayList<>(posArgs.size() + 1);
            boundArgs.add(bm.self);
            boundArgs.addAll(posArgs);
            return invokeCallable(bm.callable, boundArgs, kwArgs, line);
        }

        if (callee instanceof PyNativeFunction nf) {
            PyValue result = nf.fn.call(this, posArgs, kwArgs);
            if (result instanceof PyYield y) {
                this.sleepTicks = y.sleepTicks;
                this.pendingResumeValue = y.resumeValue;
                return true;
            }
            push(result != null ? result : PyNone.INSTANCE);
            return false;
        }

        if (callee instanceof PyFunction fn) {
            pushFunctionFrame(fn, posArgs, kwArgs, null, line);
            return false;
        }

        if (callee instanceof PyClass cls) {
            PyInstance inst = new PyInstance(cls);
            PyValue init = cls.members.get("__init__");
            if (init != null) {
                List<PyValue> initArgs = new ArrayList<>(posArgs.size() + 1);
                initArgs.add(inst);
                initArgs.addAll(posArgs);
                if (init instanceof PyFunction fn) {
                    pushFunctionFrame(fn, initArgs, kwArgs, inst, line);
                    return false;
                } else if (init instanceof PyNativeFunction nf) {
                    nf.fn.call(this, initArgs, kwArgs);
                }
            }
            push(inst);
            return false;
        }

        throw new PyError("TypeError", "Objeto do tipo '" + callee.typeName() + "' nao e chamavel", line);
    }

    private void pushFunctionFrame(PyFunction fn, List<PyValue> posArgs, Map<String, PyValue> kwArgs, PyValue returnOverride, int line) {
        if (frames.size() >= MAX_CALL_DEPTH) {
            throw new PyError("RecursionError", "Profundidade maxima de recursao atingida (" + MAX_CALL_DEPTH + ")", line);
        }
        Map<String, PyValue> fnLocals = new LinkedHashMap<>();
        int totalParams = fn.params.size();
        int firstDefaultIdx = totalParams - fn.defaults.size();

        if (posArgs.size() > totalParams) {
            throw new PyError("TypeError", fn.name + "() aceita no maximo " + totalParams + " argumentos, recebeu " + posArgs.size(), line);
        }

        for (int i = 0; i < posArgs.size(); i++) {
            fnLocals.put(fn.params.get(i), posArgs.get(i));
        }
        for (Map.Entry<String, PyValue> kw : kwArgs.entrySet()) {
            if (!fn.params.contains(kw.getKey())) {
                throw new PyError("TypeError", fn.name + "() recebeu argumento nomeado inesperado '" + kw.getKey() + "'", line);
            }
            if (fnLocals.containsKey(kw.getKey())) {
                throw new PyError("TypeError", fn.name + "() recebeu multiplos valores para '" + kw.getKey() + "'", line);
            }
            fnLocals.put(kw.getKey(), kw.getValue());
        }
        for (int i = 0; i < totalParams; i++) {
            String pName = fn.params.get(i);
            if (!fnLocals.containsKey(pName)) {
                int defIdx = i - firstDefaultIdx;
                if (defIdx >= 0 && defIdx < fn.defaults.size()) {
                    fnLocals.put(pName, fn.defaults.get(defIdx));
                } else {
                    throw new PyError("TypeError", fn.name + "() falta argumento obrigatorio '" + pName + "'", line);
                }
            }
        }

        frames.push(new Frame(fn.chunk, fnLocals, fn.globals, stack.size(), returnOverride));
    }

    private void runSubChunk(PyChunk subChunk, Map<String, PyValue> locals, Map<String, PyValue> globals) {
        int baseDepth = frames.size();
        frames.push(new Frame(subChunk, locals, globals, stack.size(), null));
        int guard = 0;
        while (frames.size() > baseDepth && state == State.RUNNING && guard < 20_000) {
            Frame f = frames.peek();
            if (f.ip >= f.chunk.code.size()) {
                frames.pop();
                break;
            }
            PyChunk.Instruction ins = f.chunk.code.get(f.ip++);
            guard++;
            executeInstruction(f, ins);
        }
        if (frames.size() > baseDepth) {
            throw new PyError("RuntimeError", "Inicializacao de classe/modulo excedeu limite de instrucoes");
        }
    }

    private PyModule loadModule(String modSpec, int line) {
        boolean returnRootPkg = false;
        String modName = modSpec;
        if (modSpec.startsWith("pkg:")) {
            returnRootPkg = true;
            modName = modSpec.substring(4);
        }

        PyModule leaf = moduleCache.get(modName);
        if (leaf == null) {
            String relPath = modName.replace('.', '/') + ".py";
            String code = host.readFile(relPath);
            if (code == null && host.fileExists("/disk/" + relPath)) {
                code = host.readFile("/disk/" + relPath);
            }
            if (code == null) {
                throw new PyError("ImportError", "Modulo nao encontrado: '" + modName + "'", line);
            }
            PyChunk modChunk = PyCompiler.compile(relPath, code);
            Map<String, PyValue> modGlobals = new LinkedHashMap<>();
            runSubChunk(modChunk, modGlobals, modGlobals);
            leaf = new PyModule(modName);
            leaf.members.putAll(modGlobals);
            moduleCache.put(modName, leaf);
        }

        if (!returnRootPkg || !modName.contains(".")) {
            return leaf;
        }
        String[] parts = modName.split("\\.");
        PyModule current = leaf;
        for (int i = parts.length - 2; i >= 0; i--) {
            String pkgName = String.join(".", Arrays.copyOfRange(parts, 0, i + 1));
            PyModule pkg = moduleCache.computeIfAbsent(pkgName, PyModule::new);
            pkg.members.put(parts[i + 1], current);
            current = pkg;
        }
        return current;
    }

    private PyValue resolveName(Frame frame, String name) {
        if (frame.locals.containsKey(name)) return frame.locals.get(name);
        if (frame.globals.containsKey(name)) return frame.globals.get(name);
        return builtins.get(name);
    }

    // ==================== OPERATIONS ====================

    private PyValue toPyConst(Object obj) {
        if (obj == null) return PyNone.INSTANCE;
        if (obj instanceof PyValue v) return v;
        if (obj instanceof Boolean b) return PyBool.of(b);
        if (obj instanceof Long l) return new PyInt(l);
        if (obj instanceof Integer i) return new PyInt(i);
        if (obj instanceof Double d) return new PyFloat(d);
        if (obj instanceof String s) return new PyString(s);
        throw new PyError("RuntimeError", "Constante invalida: " + obj);
    }

    private PyValue add(PyValue a, PyValue b) {
        if (a instanceof PyString sa && b instanceof PyString sb) return new PyString(sa.value + sb.value);
        if (a instanceof PyList la && b instanceof PyList lb) {
            List<PyValue> merged = new ArrayList<>(la.items.size() + lb.items.size());
            merged.addAll(la.items);
            merged.addAll(lb.items);
            return new PyList(merged);
        }
        if (a instanceof PyTuple ta && b instanceof PyTuple tb) {
            List<PyValue> merged = new ArrayList<>(ta.items.size() + tb.items.size());
            merged.addAll(ta.items);
            merged.addAll(tb.items);
            return new PyTuple(merged);
        }
        if (a.isNumber() && b.isNumber()) {
            if (a instanceof PyFloat || b instanceof PyFloat) return new PyFloat(a.asDouble() + b.asDouble());
            return new PyInt(a.asInt() + b.asInt());
        }
        throw new PyError("TypeError", "Operacao '+' nao suportada entre " + a.typeName() + " e " + b.typeName());
    }

    private PyValue sub(PyValue a, PyValue b) {
        if (a.isNumber() && b.isNumber()) {
            if (a instanceof PyFloat || b instanceof PyFloat) return new PyFloat(a.asDouble() - b.asDouble());
            return new PyInt(a.asInt() - b.asInt());
        }
        throw new PyError("TypeError", "Operacao '-' nao suportada entre " + a.typeName() + " e " + b.typeName());
    }

    private PyValue mul(PyValue a, PyValue b) {
        if (a instanceof PyString s && b instanceof PyInt n) return new PyString(s.value.repeat((int) Math.max(0, Math.min(n.value, 10_000))));
        if (b instanceof PyString s && a instanceof PyInt n) return new PyString(s.value.repeat((int) Math.max(0, Math.min(n.value, 10_000))));
        if (a instanceof PyList l && b instanceof PyInt n) {
            int count = (int) Math.max(0, Math.min(n.value, 10_000));
            List<PyValue> out = new ArrayList<>(l.items.size() * count);
            for (int i = 0; i < count; i++) out.addAll(l.items);
            return new PyList(out);
        }
        if (a.isNumber() && b.isNumber()) {
            if (a instanceof PyFloat || b instanceof PyFloat) return new PyFloat(a.asDouble() * b.asDouble());
            return new PyInt(a.asInt() * b.asInt());
        }
        throw new PyError("TypeError", "Operacao '*' nao suportada entre " + a.typeName() + " e " + b.typeName());
    }

    private PyValue div(PyValue a, PyValue b) {
        if (a.isNumber() && b.isNumber()) {
            double denom = b.asDouble();
            if (denom == 0.0) throw new PyError("ZeroDivisionError", "Divisao por zero");
            return new PyFloat(a.asDouble() / denom);
        }
        throw new PyError("TypeError", "Operacao '/' nao suportada entre " + a.typeName() + " e " + b.typeName());
    }

    private PyValue floorDiv(PyValue a, PyValue b) {
        if (a.isNumber() && b.isNumber()) {
            if (a instanceof PyFloat || b instanceof PyFloat) {
                double denom = b.asDouble();
                if (denom == 0.0) throw new PyError("ZeroDivisionError", "Divisao por zero");
                return new PyFloat(Math.floor(a.asDouble() / denom));
            }
            long denom = b.asInt();
            if (denom == 0) throw new PyError("ZeroDivisionError", "Divisao por zero");
            return new PyInt(Math.floorDiv(a.asInt(), denom));
        }
        throw new PyError("TypeError", "Operacao '//' nao suportada entre " + a.typeName() + " e " + b.typeName());
    }

    private PyValue mod(PyValue a, PyValue b) {
        if (a.isNumber() && b.isNumber()) {
            if (a instanceof PyFloat || b instanceof PyFloat) {
                double denom = b.asDouble();
                if (denom == 0.0) throw new PyError("ZeroDivisionError", "Modulo por zero");
                double r = a.asDouble() % denom;
                if (r != 0 && ((r < 0) != (denom < 0))) r += denom;
                return new PyFloat(r);
            }
            long denom = b.asInt();
            if (denom == 0) throw new PyError("ZeroDivisionError", "Modulo por zero");
            return new PyInt(Math.floorMod(a.asInt(), denom));
        }
        throw new PyError("TypeError", "Operacao '%' nao suportada entre " + a.typeName() + " e " + b.typeName());
    }

    private PyValue pow(PyValue a, PyValue b) {
        if (a.isNumber() && b.isNumber()) {
            if (a instanceof PyInt ia && b instanceof PyInt ib && ib.value >= 0 && ib.value <= 62) {
                double res = Math.pow(ia.value, ib.value);
                if (res <= Long.MAX_VALUE && res >= Long.MIN_VALUE) {
                    return new PyInt((long) res);
                }
            }
            return new PyFloat(Math.pow(a.asDouble(), b.asDouble()));
        }
        throw new PyError("TypeError", "Operacao '**' nao suportada entre " + a.typeName() + " e " + b.typeName());
    }

    public static int compareValues(PyValue a, PyValue b) {
        if (a.isNumber() && b.isNumber()) {
            return Double.compare(a.asDouble(), b.asDouble());
        }
        if (a instanceof PyString sa && b instanceof PyString sb) {
            return sa.value.compareTo(sb.value);
        }
        throw new PyError("TypeError", "Nao e possivel comparar " + a.typeName() + " e " + b.typeName());
    }

    private boolean contains(PyValue container, PyValue item) {
        if (container instanceof PyString s && item instanceof PyString sub) return s.value.contains(sub.value);
        if (container instanceof PyDict d) return d.containsKey(item);
        if (container instanceof PyList l) return l.items.stream().anyMatch(x -> x.pyEquals(item));
        if (container instanceof PyTuple t) return t.items.stream().anyMatch(x -> x.pyEquals(item));
        if (container instanceof PyRange r && item instanceof PyInt i) {
            long v = i.value;
            if (r.step > 0) return v >= r.start && v < r.stop && (v - r.start) % r.step == 0;
            return v <= r.start && v > r.stop && (r.start - v) % (-r.step) == 0;
        }
        throw new PyError("TypeError", "Operador 'in' nao suportado para " + container.typeName());
    }

    private boolean isSame(PyValue a, PyValue b) {
        if (a instanceof PyNone && b instanceof PyNone) return true;
        if (a instanceof PyBool ba && b instanceof PyBool bb) return ba.value == bb.value;
        return a == b;
    }

    private PyValue getIndex(PyValue obj, PyValue idx) {
        if (obj instanceof PyList l) {
            int i = normalizeIndex((int) idx.asInt(), l.items.size());
            return l.items.get(i);
        }
        if (obj instanceof PyTuple t) {
            int i = normalizeIndex((int) idx.asInt(), t.items.size());
            return t.items.get(i);
        }
        if (obj instanceof PyString s) {
            int i = normalizeIndex((int) idx.asInt(), s.value.length());
            return new PyString(String.valueOf(s.value.charAt(i)));
        }
        if (obj instanceof PyDict d) {
            PyValue val = d.get(idx);
            if (val == null) throw new PyError("KeyError", idx.toReprString());
            return val;
        }
        throw new PyError("TypeError", "'" + obj.typeName() + "' nao suporta indexacao");
    }

    private void setIndex(PyValue obj, PyValue idx, PyValue val) {
        if (obj instanceof PyList l) {
            int i = normalizeIndex((int) idx.asInt(), l.items.size());
            l.items.set(i, val);
            return;
        }
        if (obj instanceof PyDict d) {
            d.put(idx, val);
            return;
        }
        throw new PyError("TypeError", "'" + obj.typeName() + "' nao suporta atribuicao por indice");
    }

    private void deleteIndex(PyValue obj, PyValue idx) {
        if (obj instanceof PyList l) {
            int i = normalizeIndex((int) idx.asInt(), l.items.size());
            l.items.remove(i);
            return;
        }
        if (obj instanceof PyDict d) {
            if (d.entries.remove(new PyKey(idx)) == null) {
                throw new PyError("KeyError", idx.toReprString());
            }
            return;
        }
        throw new PyError("TypeError", "'" + obj.typeName() + "' nao suporta del por indice");
    }

    private int normalizeIndex(int idx, int size) {
        if (idx < 0) idx += size;
        if (idx < 0 || idx >= size) {
            throw new PyError("IndexError", "Indice " + idx + " fora dos limites (tamanho " + size + ")");
        }
        return idx;
    }

    private PyValue applySlice(PyValue obj, PyValue startVal, PyValue endVal, PyValue stepVal) {
        int len = obj.pyLen();
        int step = stepVal instanceof PyNone ? 1 : (int) stepVal.asInt();
        if (step == 0) throw new PyError("ValueError", "Step do slice nao pode ser 0");

        int start, end;
        if (step > 0) {
            start = startVal instanceof PyNone ? 0 : (int) startVal.asInt();
            end = endVal instanceof PyNone ? len : (int) endVal.asInt();
            if (start < 0) start += len;
            if (end < 0) end += len;
            start = Math.max(0, Math.min(len, start));
            end = Math.max(0, Math.min(len, end));
        } else {
            start = startVal instanceof PyNone ? len - 1 : (int) startVal.asInt();
            end = endVal instanceof PyNone ? -len - 1 : (int) endVal.asInt();
            if (start < 0) start += len;
            if (end < 0) end += len;
            start = Math.max(-1, Math.min(len - 1, start));
            end = Math.max(-1, Math.min(len - 1, end));
        }

        if (obj instanceof PyString s) {
            StringBuilder sb = new StringBuilder();
            if (step > 0) {
                for (int i = start; i < end; i += step) sb.append(s.value.charAt(i));
            } else {
                for (int i = start; i > end; i += step) sb.append(s.value.charAt(i));
            }
            return new PyString(sb.toString());
        }
        if (obj instanceof PyList l) {
            List<PyValue> out = new ArrayList<>();
            if (step > 0) {
                for (int i = start; i < end; i += step) out.add(l.items.get(i));
            } else {
                for (int i = start; i > end; i += step) out.add(l.items.get(i));
            }
            return new PyList(out);
        }
        if (obj instanceof PyTuple t) {
            List<PyValue> out = new ArrayList<>();
            if (step > 0) {
                for (int i = start; i < end; i += step) out.add(t.items.get(i));
            } else {
                for (int i = start; i > end; i += step) out.add(t.items.get(i));
            }
            return new PyTuple(out);
        }
        throw new PyError("TypeError", "'" + obj.typeName() + "' nao suporta slicing");
    }

    private String formatValue(PyValue val, String spec) {
        if (spec == null || spec.isEmpty()) {
            return val.toDisplayString();
        }
        // Support common Python format specs like .2f, 04d, >10, <10, ^10, x, X
        try {
            if (spec.endsWith("f") && val.isNumber()) {
                return String.format(Locale.ROOT, "%" + spec, val.asDouble());
            }
            if ((spec.endsWith("d") || spec.endsWith("x") || spec.endsWith("X")) && val.isNumber()) {
                return String.format(Locale.ROOT, "%" + spec, val.asInt());
            }
        } catch (Exception ignored) {
        }
        return val.toDisplayString();
    }

    // ==================== STACK HELPERS ====================

    private void push(PyValue val) {
        if (stack.size() >= MAX_STACK_SIZE) {
            throw new PyError("MemoryError", "Estouro de pilha da VM");
        }
        stack.add(val);
    }

    private PyValue pop() {
        return stack.remove(stack.size() - 1);
    }

    private PyValue peek() {
        return stack.get(stack.size() - 1);
    }

    private List<PyValue> popList(int count) {
        List<PyValue> result = new ArrayList<>(count);
        int start = stack.size() - count;
        for (int i = 0; i < count; i++) {
            result.add(stack.get(start + i));
        }
        for (int i = 0; i < count; i++) {
            stack.remove(stack.size() - 1);
        }
        return result;
    }
}
