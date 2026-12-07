package com.pythoncomputer.lang;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public abstract class PyValue {

    public abstract String typeName();

    public abstract boolean isTruthy();

    public abstract String toDisplayString();

    public String toReprString() {
        return toDisplayString();
    }

    public boolean pyEquals(PyValue other) {
        return this == other;
    }

    public PyValue getAttr(String name) {
        throw new PyError("AttributeError", "'" + typeName() + "' nao possui atributo '" + name + "'");
    }

    public void setAttr(String name, PyValue value) {
        throw new PyError("AttributeError", "Nao e possivel definir atributo '" + name + "' em '" + typeName() + "'");
    }

    public long asInt() {
        if (this instanceof PyInt i) return i.value;
        if (this instanceof PyBool b) return b.value ? 1L : 0L;
        throw new PyError("TypeError", "Esperado inteiro, recebido " + typeName());
    }

    public double asDouble() {
        if (this instanceof PyFloat f) return f.value;
        if (this instanceof PyInt i) return i.value;
        if (this instanceof PyBool b) return b.value ? 1.0 : 0.0;
        throw new PyError("TypeError", "Esperado numero, recebido " + typeName());
    }

    public boolean isNumber() {
        return this instanceof PyInt || this instanceof PyFloat || this instanceof PyBool;
    }

    public String asString() {
        if (this instanceof PyString s) return s.value;
        throw new PyError("TypeError", "Esperado string, recebido " + typeName());
    }

    public PyIterator iterate() {
        throw new PyError("TypeError", "'" + typeName() + "' nao e iteravel");
    }

    public int pyLen() {
        throw new PyError("TypeError", "Objeto do tipo '" + typeName() + "' nao possui len()");
    }

    @Override
    public String toString() {
        return toDisplayString();
    }

    // ==================== PRIMITIVES ====================

    public static final class PyNone extends PyValue {
        public static final PyNone INSTANCE = new PyNone();
        private PyNone() {}
        @Override public String typeName() { return "NoneType"; }
        @Override public boolean isTruthy() { return false; }
        @Override public String toDisplayString() { return "None"; }
        @Override public boolean pyEquals(PyValue other) { return other instanceof PyNone; }
    }

    public static final class PyBool extends PyValue {
        public static final PyBool TRUE = new PyBool(true);
        public static final PyBool FALSE = new PyBool(false);
        public final boolean value;

        private PyBool(boolean value) {
            this.value = value;
        }

        public static PyBool of(boolean b) {
            return b ? TRUE : FALSE;
        }

        @Override public String typeName() { return "bool"; }
        @Override public boolean isTruthy() { return value; }
        @Override public String toDisplayString() { return value ? "True" : "False"; }
        @Override public boolean pyEquals(PyValue other) {
            if (other instanceof PyBool b) return value == b.value;
            if (other instanceof PyInt i) return (value ? 1L : 0L) == i.value;
            if (other instanceof PyFloat f) return (value ? 1.0 : 0.0) == f.value;
            return false;
        }
    }

    public static final class PyInt extends PyValue {
        public final long value;
        public PyInt(long value) { this.value = value; }
        @Override public String typeName() { return "int"; }
        @Override public boolean isTruthy() { return value != 0; }
        @Override public String toDisplayString() { return Long.toString(value); }
        @Override public boolean pyEquals(PyValue other) {
            if (other instanceof PyInt i) return value == i.value;
            if (other instanceof PyBool b) return value == (b.value ? 1L : 0L);
            if (other instanceof PyFloat f) return value == f.value;
            return false;
        }
    }

    public static final class PyFloat extends PyValue {
        public final double value;
        public PyFloat(double value) { this.value = value; }
        @Override public String typeName() { return "float"; }
        @Override public boolean isTruthy() { return value != 0.0; }
        @Override public String toDisplayString() {
            if (Double.isNaN(value)) return "nan";
            if (Double.isInfinite(value)) return value > 0 ? "inf" : "-inf";
            String s = Double.toString(value);
            return s;
        }
        @Override public boolean pyEquals(PyValue other) {
            if (other instanceof PyFloat f) return value == f.value;
            if (other instanceof PyInt i) return value == i.value;
            if (other instanceof PyBool b) return value == (b.value ? 1.0 : 0.0);
            return false;
        }
    }

    public static final class PyString extends PyValue {
        public final String value;
        public PyString(String value) { this.value = value; }
        @Override public String typeName() { return "str"; }
        @Override public boolean isTruthy() { return !value.isEmpty(); }
        @Override public String toDisplayString() { return value; }
        @Override public String toReprString() {
            return "'" + value.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n").replace("\t", "\\t") + "'";
        }
        @Override public boolean pyEquals(PyValue other) {
            return other instanceof PyString s && value.equals(s.value);
        }
        @Override public int pyLen() { return value.length(); }
        @Override public PyIterator iterate() {
            List<PyValue> chars = new ArrayList<>(value.length());
            for (int i = 0; i < value.length(); i++) {
                chars.add(new PyString(String.valueOf(value.charAt(i))));
            }
            return new PyIterator(chars.iterator());
        }

        @Override
        public PyValue getAttr(String name) {
            return switch (name) {
                case "upper" -> new PyNativeFunction("str.upper", (vm, args, kw) -> new PyString(value.toUpperCase()));
                case "lower" -> new PyNativeFunction("str.lower", (vm, args, kw) -> new PyString(value.toLowerCase()));
                case "strip" -> new PyNativeFunction("str.strip", (vm, args, kw) -> {
                    if (args.isEmpty()) return new PyString(value.trim());
                    String chars = args.get(0).asString();
                    int s = 0, e = value.length();
                    while (s < e && chars.indexOf(value.charAt(s)) >= 0) s++;
                    while (e > s && chars.indexOf(value.charAt(e - 1)) >= 0) e--;
                    return new PyString(value.substring(s, e));
                });
                case "lstrip" -> new PyNativeFunction("str.lstrip", (vm, args, kw) -> new PyString(value.stripLeading()));
                case "rstrip" -> new PyNativeFunction("str.rstrip", (vm, args, kw) -> new PyString(value.stripTrailing()));
                case "split" -> new PyNativeFunction("str.split", (vm, args, kw) -> {
                    List<PyValue> out = new ArrayList<>();
                    if (args.isEmpty() || args.get(0) instanceof PyNone) {
                        String trimmed = value.trim();
                        if (!trimmed.isEmpty()) {
                            for (String part : trimmed.split("\\s+")) {
                                out.add(new PyString(part));
                            }
                        }
                    } else {
                        String sep = args.get(0).asString();
                        if (sep.isEmpty()) throw new PyError("ValueError", "Separador vazio em split()");
                        int idx = 0, found;
                        while ((found = value.indexOf(sep, idx)) >= 0) {
                            out.add(new PyString(value.substring(idx, found)));
                            idx = found + sep.length();
                        }
                        out.add(new PyString(value.substring(idx)));
                    }
                    return new PyList(out);
                });
                case "join" -> new PyNativeFunction("str.join", (vm, args, kw) -> {
                    if (args.size() != 1) throw new PyError("TypeError", "join() espera 1 argumento");
                    StringBuilder sb = new StringBuilder();
                    PyIterator it = args.get(0).iterate();
                    boolean first = true;
                    while (it.hasNext()) {
                        if (!first) sb.append(value);
                        first = false;
                        sb.append(it.next().asString());
                    }
                    return new PyString(sb.toString());
                });
                case "replace" -> new PyNativeFunction("str.replace", (vm, args, kw) -> {
                    if (args.size() < 2) throw new PyError("TypeError", "replace() espera 2 argumentos");
                    return new PyString(value.replace(args.get(0).asString(), args.get(1).asString()));
                });
                case "startswith" -> new PyNativeFunction("str.startswith", (vm, args, kw) -> {
                    if (args.size() != 1) throw new PyError("TypeError", "startswith() espera 1 argumento");
                    return PyBool.of(value.startsWith(args.get(0).asString()));
                });
                case "endswith" -> new PyNativeFunction("str.endswith", (vm, args, kw) -> {
                    if (args.size() != 1) throw new PyError("TypeError", "endswith() espera 1 argumento");
                    return PyBool.of(value.endsWith(args.get(0).asString()));
                });
                case "find" -> new PyNativeFunction("str.find", (vm, args, kw) -> {
                    if (args.isEmpty()) throw new PyError("TypeError", "find() espera ao menos 1 argumento");
                    int from = args.size() > 1 ? (int) args.get(1).asInt() : 0;
                    return new PyInt(value.indexOf(args.get(0).asString(), from));
                });
                case "count" -> new PyNativeFunction("str.count", (vm, args, kw) -> {
                    if (args.size() != 1) throw new PyError("TypeError", "count() espera 1 argumento");
                    String sub = args.get(0).asString();
                    if (sub.isEmpty()) return new PyInt(value.length() + 1L);
                    int count = 0, idx = 0;
                    while ((idx = value.indexOf(sub, idx)) >= 0) {
                        count++;
                        idx += sub.length();
                    }
                    return new PyInt(count);
                });
                case "isdigit" -> new PyNativeFunction("str.isdigit", (vm, args, kw) ->
                        PyBool.of(!value.isEmpty() && value.chars().allMatch(Character::isDigit)));
                case "isalpha" -> new PyNativeFunction("str.isalpha", (vm, args, kw) ->
                        PyBool.of(!value.isEmpty() && value.chars().allMatch(Character::isLetter)));
                case "capitalize" -> new PyNativeFunction("str.capitalize", (vm, args, kw) ->
                        new PyString(value.isEmpty() ? "" : Character.toUpperCase(value.charAt(0)) + value.substring(1).toLowerCase()));
                case "zfill" -> new PyNativeFunction("str.zfill", (vm, args, kw) -> {
                    int width = (int) args.get(0).asInt();
                    if (value.length() >= width) return this;
                    return new PyString("0".repeat(width - value.length()) + value);
                });
                case "ljust" -> new PyNativeFunction("str.ljust", (vm, args, kw) -> {
                    int width = (int) args.get(0).asInt();
                    String fill = args.size() > 1 ? args.get(1).asString() : " ";
                    if (value.length() >= width) return this;
                    return new PyString(value + fill.repeat(width - value.length()));
                });
                case "rjust" -> new PyNativeFunction("str.rjust", (vm, args, kw) -> {
                    int width = (int) args.get(0).asInt();
                    String fill = args.size() > 1 ? args.get(1).asString() : " ";
                    if (value.length() >= width) return this;
                    return new PyString(fill.repeat(width - value.length()) + value);
                });
                case "center" -> new PyNativeFunction("str.center", (vm, args, kw) -> {
                    int width = (int) args.get(0).asInt();
                    String fill = args.size() > 1 ? args.get(1).asString() : " ";
                    if (value.length() >= width) return this;
                    int total = width - value.length();
                    int left = total / 2;
                    int right = total - left;
                    return new PyString(fill.repeat(left) + value + fill.repeat(right));
                });
                default -> super.getAttr(name);
            };
        }
    }

    // ==================== COLLECTIONS ====================

    public static final class PyList extends PyValue {
        public final List<PyValue> items;
        public PyList(List<PyValue> items) { this.items = new ArrayList<>(items); }
        @Override public String typeName() { return "list"; }
        @Override public boolean isTruthy() { return !items.isEmpty(); }
        @Override public int pyLen() { return items.size(); }
        @Override public PyIterator iterate() { return new PyIterator(new ArrayList<>(items).iterator()); }

        @Override public String toDisplayString() {
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(items.get(i).toReprString());
            }
            sb.append("]");
            return sb.toString();
        }

        @Override public boolean pyEquals(PyValue other) {
            if (!(other instanceof PyList o) || items.size() != o.items.size()) return false;
            for (int i = 0; i < items.size(); i++) {
                if (!items.get(i).pyEquals(o.items.get(i))) return false;
            }
            return true;
        }

        @Override
        public PyValue getAttr(String name) {
            return switch (name) {
                case "append" -> new PyNativeFunction("list.append", (vm, args, kw) -> {
                    if (args.size() != 1) throw new PyError("TypeError", "append() espera 1 argumento");
                    items.add(args.get(0));
                    return PyNone.INSTANCE;
                });
                case "extend" -> new PyNativeFunction("list.extend", (vm, args, kw) -> {
                    if (args.size() != 1) throw new PyError("TypeError", "extend() espera 1 argumento");
                    PyIterator it = args.get(0).iterate();
                    while (it.hasNext()) items.add(it.next());
                    return PyNone.INSTANCE;
                });
                case "pop" -> new PyNativeFunction("list.pop", (vm, args, kw) -> {
                    if (items.isEmpty()) throw new PyError("IndexError", "pop em lista vazia");
                    int idx = args.isEmpty() ? items.size() - 1 : (int) args.get(0).asInt();
                    if (idx < 0) idx += items.size();
                    if (idx < 0 || idx >= items.size()) throw new PyError("IndexError", "Indice fora dos limites");
                    return items.remove(idx);
                });
                case "insert" -> new PyNativeFunction("list.insert", (vm, args, kw) -> {
                    if (args.size() != 2) throw new PyError("TypeError", "insert() espera 2 argumentos");
                    int idx = (int) args.get(0).asInt();
                    if (idx < 0) idx = Math.max(0, items.size() + idx);
                    if (idx > items.size()) idx = items.size();
                    items.add(idx, args.get(1));
                    return PyNone.INSTANCE;
                });
                case "remove" -> new PyNativeFunction("list.remove", (vm, args, kw) -> {
                    if (args.size() != 1) throw new PyError("TypeError", "remove() espera 1 argumento");
                    for (int i = 0; i < items.size(); i++) {
                        if (items.get(i).pyEquals(args.get(0))) {
                            items.remove(i);
                            return PyNone.INSTANCE;
                        }
                    }
                    throw new PyError("ValueError", "Elemento nao encontrado na lista");
                });
                case "clear" -> new PyNativeFunction("list.clear", (vm, args, kw) -> {
                    items.clear();
                    return PyNone.INSTANCE;
                });
                case "copy" -> new PyNativeFunction("list.copy", (vm, args, kw) -> new PyList(items));
                case "reverse" -> new PyNativeFunction("list.reverse", (vm, args, kw) -> {
                    Collections.reverse(items);
                    return PyNone.INSTANCE;
                });
                case "sort" -> new PyNativeFunction("list.sort", (vm, args, kw) -> {
                    boolean reverse = kw.containsKey("reverse") && kw.get("reverse").isTruthy();
                    Comparator<PyValue> cmp = PyVm::compareValues;
                    items.sort(reverse ? cmp.reversed() : cmp);
                    return PyNone.INSTANCE;
                });
                case "index" -> new PyNativeFunction("list.index", (vm, args, kw) -> {
                    if (args.size() != 1) throw new PyError("TypeError", "index() espera 1 argumento");
                    for (int i = 0; i < items.size(); i++) {
                        if (items.get(i).pyEquals(args.get(0))) return new PyInt(i);
                    }
                    throw new PyError("ValueError", "Valor nao esta na lista");
                });
                case "count" -> new PyNativeFunction("list.count", (vm, args, kw) -> {
                    if (args.size() != 1) throw new PyError("TypeError", "count() espera 1 argumento");
                    long c = 0;
                    for (PyValue v : items) if (v.pyEquals(args.get(0))) c++;
                    return new PyInt(c);
                });
                default -> super.getAttr(name);
            };
        }
    }

    public static final class PyTuple extends PyValue {
        public final List<PyValue> items;
        public PyTuple(List<PyValue> items) { this.items = List.copyOf(items); }
        @Override public String typeName() { return "tuple"; }
        @Override public boolean isTruthy() { return !items.isEmpty(); }
        @Override public int pyLen() { return items.size(); }
        @Override public PyIterator iterate() { return new PyIterator(items.iterator()); }

        @Override public String toDisplayString() {
            StringBuilder sb = new StringBuilder("(");
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(items.get(i).toReprString());
            }
            if (items.size() == 1) sb.append(",");
            sb.append(")");
            return sb.toString();
        }

        @Override public boolean pyEquals(PyValue other) {
            if (!(other instanceof PyTuple o) || items.size() != o.items.size()) return false;
            for (int i = 0; i < items.size(); i++) {
                if (!items.get(i).pyEquals(o.items.get(i))) return false;
            }
            return true;
        }
    }

    public static final class PyKey {
        public final PyValue value;
        public PyKey(PyValue value) {
            if (value instanceof PyList || value instanceof PyDict) {
                throw new PyError("TypeError", "Tipo nao hashavel para chave de dict: " + value.typeName());
            }
            this.value = value;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof PyKey k && value.pyEquals(k.value);
        }

        @Override
        public int hashCode() {
            if (value instanceof PyInt i) return Long.hashCode(i.value);
            if (value instanceof PyBool b) return Long.hashCode(b.value ? 1L : 0L);
            if (value instanceof PyFloat f) return f.value == (long) f.value ? Long.hashCode((long) f.value) : Double.hashCode(f.value);
            if (value instanceof PyString s) return s.value.hashCode();
            if (value instanceof PyNone) return 0;
            if (value instanceof PyTuple t) return Objects.hash(t.items.stream().map(PyKey::new).toArray());
            return System.identityHashCode(value);
        }
    }

    public static final class PyDict extends PyValue {
        public final LinkedHashMap<PyKey, PyValue> entries = new LinkedHashMap<>();

        public PyDict() {}

        public void put(PyValue key, PyValue val) {
            entries.put(new PyKey(key), val);
        }

        public PyValue get(PyValue key) {
            return entries.get(new PyKey(key));
        }

        public boolean containsKey(PyValue key) {
            return entries.containsKey(new PyKey(key));
        }

        @Override public String typeName() { return "dict"; }
        @Override public boolean isTruthy() { return !entries.isEmpty(); }
        @Override public int pyLen() { return entries.size(); }

        @Override public PyIterator iterate() {
            List<PyValue> keys = new ArrayList<>(entries.size());
            for (PyKey k : entries.keySet()) keys.add(k.value);
            return new PyIterator(keys.iterator());
        }

        @Override public String toDisplayString() {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<PyKey, PyValue> e : entries.entrySet()) {
                if (!first) sb.append(", ");
                first = false;
                sb.append(e.getKey().value.toReprString()).append(": ").append(e.getValue().toReprString());
            }
            sb.append("}");
            return sb.toString();
        }

        @Override public boolean pyEquals(PyValue other) {
            if (!(other instanceof PyDict o) || entries.size() != o.entries.size()) return false;
            for (Map.Entry<PyKey, PyValue> e : entries.entrySet()) {
                PyValue ov = o.entries.get(e.getKey());
                if (ov == null || !e.getValue().pyEquals(ov)) return false;
            }
            return true;
        }

        @Override
        public PyValue getAttr(String name) {
            return switch (name) {
                case "keys" -> new PyNativeFunction("dict.keys", (vm, args, kw) -> {
                    List<PyValue> list = new ArrayList<>();
                    for (PyKey k : entries.keySet()) list.add(k.value);
                    return new PyList(list);
                });
                case "values" -> new PyNativeFunction("dict.values", (vm, args, kw) -> new PyList(new ArrayList<>(entries.values())));
                case "items" -> new PyNativeFunction("dict.items", (vm, args, kw) -> {
                    List<PyValue> list = new ArrayList<>();
                    for (Map.Entry<PyKey, PyValue> e : entries.entrySet()) {
                        list.add(new PyTuple(List.of(e.getKey().value, e.getValue())));
                    }
                    return new PyList(list);
                });
                case "get" -> new PyNativeFunction("dict.get", (vm, args, kw) -> {
                    if (args.isEmpty()) throw new PyError("TypeError", "get() espera ao menos 1 argumento");
                    PyValue found = get(args.get(0));
                    if (found != null) return found;
                    return args.size() > 1 ? args.get(1) : PyNone.INSTANCE;
                });
                case "pop" -> new PyNativeFunction("dict.pop", (vm, args, kw) -> {
                    if (args.isEmpty()) throw new PyError("TypeError", "pop() espera ao menos 1 argumento");
                    PyValue removed = entries.remove(new PyKey(args.get(0)));
                    if (removed != null) return removed;
                    if (args.size() > 1) return args.get(1);
                    throw new PyError("KeyError", args.get(0).toReprString());
                });
                case "update" -> new PyNativeFunction("dict.update", (vm, args, kw) -> {
                    if (args.size() == 1 && args.get(0) instanceof PyDict other) {
                        entries.putAll(other.entries);
                    }
                    for (Map.Entry<String, PyValue> e : kw.entrySet()) {
                        put(new PyString(e.getKey()), e.getValue());
                    }
                    return PyNone.INSTANCE;
                });
                case "clear" -> new PyNativeFunction("dict.clear", (vm, args, kw) -> {
                    entries.clear();
                    return PyNone.INSTANCE;
                });
                case "copy" -> new PyNativeFunction("dict.copy", (vm, args, kw) -> {
                    PyDict copy = new PyDict();
                    copy.entries.putAll(entries);
                    return copy;
                });
                default -> super.getAttr(name);
            };
        }
    }

    public static final class PyRange extends PyValue {
        public final long start, stop, step;

        public PyRange(long start, long stop, long step) {
            if (step == 0) throw new PyError("ValueError", "range() step nao pode ser 0");
            this.start = start;
            this.stop = stop;
            this.step = step;
        }

        @Override public String typeName() { return "range"; }
        @Override public boolean isTruthy() { return pyLen() > 0; }
        @Override public String toDisplayString() {
            return step == 1 ? "range(" + start + ", " + stop + ")" : "range(" + start + ", " + stop + ", " + step + ")";
        }

        @Override public int pyLen() {
            if (step > 0) {
                return stop <= start ? 0 : (int) ((stop - start - 1) / step + 1);
            } else {
                return stop >= start ? 0 : (int) ((start - stop - 1) / (-step) + 1);
            }
        }

        @Override public PyIterator iterate() {
            return new PyIterator(new Iterator<>() {
                long cur = start;
                @Override public boolean hasNext() {
                    return step > 0 ? cur < stop : cur > stop;
                }
                @Override public PyValue next() {
                    long v = cur;
                    cur += step;
                    return new PyInt(v);
                }
            });
        }
    }

    // ==================== CALLABLES, OBJECTS, MODULES ====================

    @FunctionalInterface
    public interface NativeCallable {
        PyValue call(PyVm vm, List<PyValue> posArgs, Map<String, PyValue> kwArgs);
    }

    public static final class PyNativeFunction extends PyValue {
        public final String name;
        public final NativeCallable fn;

        public PyNativeFunction(String name, NativeCallable fn) {
            this.name = name;
            this.fn = fn;
        }

        @Override public String typeName() { return "builtin_function"; }
        @Override public boolean isTruthy() { return true; }
        @Override public String toDisplayString() { return "<builtin " + name + ">"; }
    }

    public static final class PyYield extends PyValue {
        public final int sleepTicks;
        public final PyValue resumeValue;

        public PyYield(int sleepTicks, PyValue resumeValue) {
            this.sleepTicks = Math.max(1, sleepTicks);
            this.resumeValue = resumeValue;
        }

        @Override public String typeName() { return "yield"; }
        @Override public boolean isTruthy() { return false; }
        @Override public String toDisplayString() { return "<yield>"; }
    }

    public static final class PyFunction extends PyValue {
        public final String name;
        public final List<String> params;
        public final List<PyValue> defaults;
        public final PyChunk chunk;
        public final Map<String, PyValue> globals;

        public PyFunction(String name, List<String> params, List<PyValue> defaults, PyChunk chunk, Map<String, PyValue> globals) {
            this.name = name;
            this.params = params;
            this.defaults = defaults;
            this.chunk = chunk;
            this.globals = globals;
        }

        @Override public String typeName() { return "function"; }
        @Override public boolean isTruthy() { return true; }
        @Override public String toDisplayString() { return "<function " + name + ">"; }
    }

    public static final class PyClass extends PyValue {
        public final String name;
        public final Map<String, PyValue> members;

        public PyClass(String name, Map<String, PyValue> members) {
            this.name = name;
            this.members = members;
        }

        @Override public String typeName() { return "type"; }
        @Override public boolean isTruthy() { return true; }
        @Override public String toDisplayString() { return "<class '" + name + "'>"; }

        @Override public PyValue getAttr(String attr) {
            PyValue v = members.get(attr);
            if (v != null) return v;
            return super.getAttr(attr);
        }
    }

    public static final class PyInstance extends PyValue {
        public final PyClass pyClass;
        public final Map<String, PyValue> fields = new LinkedHashMap<>();

        public PyInstance(PyClass pyClass) {
            this.pyClass = pyClass;
        }

        @Override public String typeName() { return pyClass.name; }
        @Override public boolean isTruthy() { return true; }
        @Override public String toDisplayString() { return "<" + pyClass.name + " object>"; }

        @Override public PyValue getAttr(String attr) {
            if (fields.containsKey(attr)) return fields.get(attr);
            PyValue m = pyClass.members.get(attr);
            if (m instanceof PyFunction || m instanceof PyNativeFunction) {
                return new PyBoundMethod(this, m);
            }
            if (m != null) return m;
            return super.getAttr(attr);
        }

        @Override public void setAttr(String attr, PyValue value) {
            fields.put(attr, value);
        }
    }

    public static final class PyBoundMethod extends PyValue {
        public final PyValue self;
        public final PyValue callable;

        public PyBoundMethod(PyValue self, PyValue callable) {
            this.self = self;
            this.callable = callable;
        }

        @Override public String typeName() { return "method"; }
        @Override public boolean isTruthy() { return true; }
        @Override public String toDisplayString() { return "<bound method " + callable.toDisplayString() + ">"; }
    }

    public static final class PyModule extends PyValue {
        public final String name;
        public final Map<String, PyValue> members = new LinkedHashMap<>();

        public PyModule(String name) {
            this.name = name;
        }

        public PyModule addFunc(String funcName, NativeCallable fn) {
            members.put(funcName, new PyNativeFunction(name + "." + funcName, fn));
            return this;
        }

        public PyModule addValue(String valName, PyValue value) {
            members.put(valName, value);
            return this;
        }

        @Override public String typeName() { return "module"; }
        @Override public boolean isTruthy() { return true; }
        @Override public String toDisplayString() { return "<module '" + name + "'>"; }

        @Override public PyValue getAttr(String attr) {
            PyValue v = members.get(attr);
            if (v != null) return v;
            throw new PyError("AttributeError", "Modulo '" + name + "' nao possui '" + attr + "'");
        }
    }

    public static final class PyIterator extends PyValue {
        private final Iterator<PyValue> it;
        public PyIterator(Iterator<PyValue> it) { this.it = it; }
        public boolean hasNext() { return it.hasNext(); }
        public PyValue next() { return it.next(); }
        @Override public String typeName() { return "iterator"; }
        @Override public boolean isTruthy() { return true; }
        @Override public String toDisplayString() { return "<iterator>"; }
        @Override public PyIterator iterate() { return this; }
    }
}
