package com.pythoncomputer.lang;

import com.pythoncomputer.lang.PyValue.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class PyStdLib {
    private PyStdLib() {}

    public static Map<String, PyValue> createBuiltins(PyHost host) {
        Map<String, PyValue> b = new LinkedHashMap<>();

        b.put("print", new PyNativeFunction("print", (vm, args, kw) -> {
            String sep = kw.containsKey("sep") ? kw.get("sep").toDisplayString() : " ";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < args.size(); i++) {
                if (i > 0) sb.append(sep);
                sb.append(args.get(i).toDisplayString());
            }
            host.print(sb.toString());
            return PyNone.INSTANCE;
        }));

        b.put("len", new PyNativeFunction("len", (vm, args, kw) -> {
            requireArgs("len", args, 1, 1);
            return new PyInt(args.get(0).pyLen());
        }));

        b.put("range", new PyNativeFunction("range", (vm, args, kw) -> {
            requireArgs("range", args, 1, 3);
            if (args.size() == 1) return new PyRange(0, args.get(0).asInt(), 1);
            if (args.size() == 2) return new PyRange(args.get(0).asInt(), args.get(1).asInt(), 1);
            return new PyRange(args.get(0).asInt(), args.get(1).asInt(), args.get(2).asInt());
        }));

        b.put("str", new PyNativeFunction("str", (vm, args, kw) -> {
            if (args.isEmpty()) return new PyString("");
            return new PyString(args.get(0).toDisplayString());
        }));

        b.put("int", new PyNativeFunction("int", (vm, args, kw) -> {
            if (args.isEmpty()) return new PyInt(0);
            PyValue v = args.get(0);
            if (v instanceof PyInt i) return i;
            if (v instanceof PyBool bl) return new PyInt(bl.value ? 1L : 0L);
            if (v instanceof PyFloat f) return new PyInt((long) f.value);
            if (v instanceof PyString s) {
                int base = args.size() > 1 ? (int) args.get(1).asInt() : 10;
                try {
                    return new PyInt(Long.parseLong(s.value.trim(), base));
                } catch (NumberFormatException e) {
                    throw new PyError("ValueError", "Nao foi possivel converter '" + s.value + "' para int");
                }
            }
            throw new PyError("TypeError", "int() nao aceita " + v.typeName());
        }));

        b.put("float", new PyNativeFunction("float", (vm, args, kw) -> {
            if (args.isEmpty()) return new PyFloat(0.0);
            PyValue v = args.get(0);
            if (v.isNumber()) return new PyFloat(v.asDouble());
            if (v instanceof PyString s) {
                try {
                    return new PyFloat(Double.parseDouble(s.value.trim()));
                } catch (NumberFormatException e) {
                    throw new PyError("ValueError", "Nao foi possivel converter '" + s.value + "' para float");
                }
            }
            throw new PyError("TypeError", "float() nao aceita " + v.typeName());
        }));

        b.put("bool", new PyNativeFunction("bool", (vm, args, kw) ->
                args.isEmpty() ? PyBool.FALSE : PyBool.of(args.get(0).isTruthy())));

        b.put("type", new PyNativeFunction("type", (vm, args, kw) -> {
            requireArgs("type", args, 1, 1);
            return new PyString(args.get(0).typeName());
        }));

        b.put("abs", new PyNativeFunction("abs", (vm, args, kw) -> {
            requireArgs("abs", args, 1, 1);
            PyValue v = args.get(0);
            if (v instanceof PyInt i) return new PyInt(Math.abs(i.value));
            if (v instanceof PyFloat f) return new PyFloat(Math.abs(f.value));
            throw new PyError("TypeError", "abs() espera numero");
        }));

        b.put("round", new PyNativeFunction("round", (vm, args, kw) -> {
            requireArgs("round", args, 1, 2);
            double v = args.get(0).asDouble();
            if (args.size() == 1) return new PyInt(Math.round(v));
            int digits = (int) args.get(1).asInt();
            double factor = Math.pow(10, digits);
            return new PyFloat(Math.round(v * factor) / factor);
        }));

        b.put("min", new PyNativeFunction("min", (vm, args, kw) -> {
            List<PyValue> items = collectVarOrIterable("min", args);
            if (items.isEmpty()) throw new PyError("ValueError", "min() em sequencia vazia");
            PyValue best = items.get(0);
            for (int i = 1; i < items.size(); i++) {
                if (PyVm.compareValues(items.get(i), best) < 0) best = items.get(i);
            }
            return best;
        }));

        b.put("max", new PyNativeFunction("max", (vm, args, kw) -> {
            List<PyValue> items = collectVarOrIterable("max", args);
            if (items.isEmpty()) throw new PyError("ValueError", "max() em sequencia vazia");
            PyValue best = items.get(0);
            for (int i = 1; i < items.size(); i++) {
                if (PyVm.compareValues(items.get(i), best) > 0) best = items.get(i);
            }
            return best;
        }));

        b.put("sum", new PyNativeFunction("sum", (vm, args, kw) -> {
            requireArgs("sum", args, 1, 2);
            boolean isFloat = false;
            long intAcc = 0;
            double floatAcc = 0;
            if (args.size() == 2) {
                if (args.get(1) instanceof PyFloat f) { isFloat = true; floatAcc = f.value; }
                else intAcc = args.get(1).asInt();
            }
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) {
                PyValue v = it.next();
                if (v instanceof PyFloat f) {
                    if (!isFloat) { isFloat = true; floatAcc = intAcc; }
                    floatAcc += f.value;
                } else {
                    if (isFloat) floatAcc += v.asDouble();
                    else intAcc += v.asInt();
                }
            }
            return isFloat ? new PyFloat(floatAcc) : new PyInt(intAcc);
        }));

        b.put("list", new PyNativeFunction("list", (vm, args, kw) -> {
            if (args.isEmpty()) return new PyList(List.of());
            List<PyValue> out = new ArrayList<>();
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) out.add(it.next());
            return new PyList(out);
        }));

        b.put("tuple", new PyNativeFunction("tuple", (vm, args, kw) -> {
            if (args.isEmpty()) return new PyTuple(List.of());
            List<PyValue> out = new ArrayList<>();
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) out.add(it.next());
            return new PyTuple(out);
        }));

        b.put("dict", new PyNativeFunction("dict", (vm, args, kw) -> {
            PyDict d = new PyDict();
            for (Map.Entry<String, PyValue> e : kw.entrySet()) {
                d.put(new PyString(e.getKey()), e.getValue());
            }
            return d;
        }));

        b.put("sorted", new PyNativeFunction("sorted", (vm, args, kw) -> {
            requireArgs("sorted", args, 1, 1);
            List<PyValue> out = new ArrayList<>();
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) out.add(it.next());
            boolean reverse = kw.containsKey("reverse") && kw.get("reverse").isTruthy();
            Comparator<PyValue> cmp = PyVm::compareValues;
            out.sort(reverse ? cmp.reversed() : cmp);
            return new PyList(out);
        }));

        b.put("reversed", new PyNativeFunction("reversed", (vm, args, kw) -> {
            requireArgs("reversed", args, 1, 1);
            List<PyValue> out = new ArrayList<>();
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) out.add(it.next());
            Collections.reverse(out);
            return new PyList(out);
        }));

        b.put("enumerate", new PyNativeFunction("enumerate", (vm, args, kw) -> {
            requireArgs("enumerate", args, 1, 2);
            long idx = args.size() == 2 ? args.get(1).asInt() : 0;
            List<PyValue> out = new ArrayList<>();
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) {
                out.add(new PyTuple(List.of(new PyInt(idx++), it.next())));
            }
            return new PyList(out);
        }));

        b.put("zip", new PyNativeFunction("zip", (vm, args, kw) -> {
            if (args.isEmpty()) return new PyList(List.of());
            List<PyIterator> iters = new ArrayList<>();
            for (PyValue a : args) iters.add(a.iterate());
            List<PyValue> out = new ArrayList<>();
            while (true) {
                List<PyValue> tuple = new ArrayList<>();
                for (PyIterator it : iters) {
                    if (!it.hasNext()) return new PyList(out);
                    tuple.add(it.next());
                }
                out.add(new PyTuple(tuple));
            }
        }));

        b.put("any", new PyNativeFunction("any", (vm, args, kw) -> {
            requireArgs("any", args, 1, 1);
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) if (it.next().isTruthy()) return PyBool.TRUE;
            return PyBool.FALSE;
        }));

        b.put("all", new PyNativeFunction("all", (vm, args, kw) -> {
            requireArgs("all", args, 1, 1);
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) if (!it.next().isTruthy()) return PyBool.FALSE;
            return PyBool.TRUE;
        }));

        b.put("chr", new PyNativeFunction("chr", (vm, args, kw) -> {
            requireArgs("chr", args, 1, 1);
            return new PyString(String.valueOf((char) args.get(0).asInt()));
        }));

        b.put("ord", new PyNativeFunction("ord", (vm, args, kw) -> {
            requireArgs("ord", args, 1, 1);
            String s = args.get(0).asString();
            if (s.length() != 1) throw new PyError("TypeError", "ord() espera 1 caractere");
            return new PyInt(s.charAt(0));
        }));

        b.put("hex", new PyNativeFunction("hex", (vm, args, kw) -> {
            requireArgs("hex", args, 1, 1);
            return new PyString("0x" + Long.toHexString(args.get(0).asInt()));
        }));

        b.put("bin", new PyNativeFunction("bin", (vm, args, kw) -> {
            requireArgs("bin", args, 1, 1);
            return new PyString("0b" + Long.toBinaryString(args.get(0).asInt()));
        }));

        b.put("open", new PyNativeFunction("open", (vm, args, kw) -> {
            requireArgs("open", args, 1, 2);
            String path = args.get(0).asString();
            String mode = args.size() > 1 ? args.get(1).asString() : "r";
            return createFileHandle(host, path, mode);
        }));

        return b;
    }

    private static PyValue createFileHandle(PyHost host, String path, String mode) {
        final StringBuilder buffer = new StringBuilder();
        if ("a".equals(mode)) {
            String existing = host.readFile(path);
            if (existing != null) buffer.append(existing);
        }
        PyModule handle = new PyModule("file:" + path);
        handle.addFunc("read", (vm, args, kw) -> {
            String content = host.readFile(path);
            if (content == null) throw new PyError("FileNotFoundError", "Arquivo nao encontrado: " + path);
            return new PyString(content);
        });
        handle.addFunc("readlines", (vm, args, kw) -> {
            String content = host.readFile(path);
            if (content == null) throw new PyError("FileNotFoundError", "Arquivo nao encontrado: " + path);
            List<PyValue> lines = new ArrayList<>();
            for (String line : content.split("\n", -1)) {
                lines.add(new PyString(line));
            }
            return new PyList(lines);
        });
        handle.addFunc("write", (vm, args, kw) -> {
            requireArgs("write", args, 1, 1);
            String text = args.get(0).asString();
            buffer.append(text);
            host.writeFile(path, buffer.toString());
            return new PyInt(text.length());
        });
        handle.addFunc("close", (vm, args, kw) -> PyNone.INSTANCE);
        return handle;
    }

    public static Map<String, PyModule> createStdModules(PyHost host) {
        Map<String, PyModule> mods = new LinkedHashMap<>();

        // time module
        PyModule timeMod = new PyModule("time");
        timeMod.addFunc("sleep", (vm, args, kw) -> {
            requireArgs("time.sleep", args, 1, 1);
            double seconds = Math.max(0.0, args.get(0).asDouble());
            int ticks = Math.max(1, (int) Math.round(seconds * 20.0));
            return new PyYield(ticks, PyNone.INSTANCE);
        });
        timeMod.addFunc("ticks", (vm, args, kw) -> new PyInt(host.getGameTicks()));
        timeMod.addFunc("clock", (vm, args, kw) -> new PyFloat(host.getGameTicks() / 20.0));
        mods.put("time", timeMod);

        // math module
        PyModule mathMod = new PyModule("math");
        mathMod.addValue("pi", new PyFloat(Math.PI));
        mathMod.addValue("e", new PyFloat(Math.E));
        mathMod.addValue("tau", new PyFloat(Math.PI * 2.0));
        mathMod.addFunc("sin", (vm, args, kw) -> { requireArgs("sin", args, 1, 1); return new PyFloat(Math.sin(args.get(0).asDouble())); });
        mathMod.addFunc("cos", (vm, args, kw) -> { requireArgs("cos", args, 1, 1); return new PyFloat(Math.cos(args.get(0).asDouble())); });
        mathMod.addFunc("tan", (vm, args, kw) -> { requireArgs("tan", args, 1, 1); return new PyFloat(Math.tan(args.get(0).asDouble())); });
        mathMod.addFunc("asin", (vm, args, kw) -> { requireArgs("asin", args, 1, 1); return new PyFloat(Math.asin(args.get(0).asDouble())); });
        mathMod.addFunc("acos", (vm, args, kw) -> { requireArgs("acos", args, 1, 1); return new PyFloat(Math.acos(args.get(0).asDouble())); });
        mathMod.addFunc("atan", (vm, args, kw) -> { requireArgs("atan", args, 1, 1); return new PyFloat(Math.atan(args.get(0).asDouble())); });
        mathMod.addFunc("atan2", (vm, args, kw) -> { requireArgs("atan2", args, 2, 2); return new PyFloat(Math.atan2(args.get(0).asDouble(), args.get(1).asDouble())); });
        mathMod.addFunc("sqrt", (vm, args, kw) -> { requireArgs("sqrt", args, 1, 1); return new PyFloat(Math.sqrt(args.get(0).asDouble())); });
        mathMod.addFunc("pow", (vm, args, kw) -> { requireArgs("pow", args, 2, 2); return new PyFloat(Math.pow(args.get(0).asDouble(), args.get(1).asDouble())); });
        mathMod.addFunc("floor", (vm, args, kw) -> { requireArgs("floor", args, 1, 1); return new PyInt((long) Math.floor(args.get(0).asDouble())); });
        mathMod.addFunc("ceil", (vm, args, kw) -> { requireArgs("ceil", args, 1, 1); return new PyInt((long) Math.ceil(args.get(0).asDouble())); });
        mathMod.addFunc("fabs", (vm, args, kw) -> { requireArgs("fabs", args, 1, 1); return new PyFloat(Math.abs(args.get(0).asDouble())); });
        mathMod.addFunc("log", (vm, args, kw) -> {
            requireArgs("log", args, 1, 2);
            double v = Math.log(args.get(0).asDouble());
            if (args.size() == 2) v /= Math.log(args.get(1).asDouble());
            return new PyFloat(v);
        });
        mathMod.addFunc("log10", (vm, args, kw) -> { requireArgs("log10", args, 1, 1); return new PyFloat(Math.log10(args.get(0).asDouble())); });
        mathMod.addFunc("exp", (vm, args, kw) -> { requireArgs("exp", args, 1, 1); return new PyFloat(Math.exp(args.get(0).asDouble())); });
        mathMod.addFunc("radians", (vm, args, kw) -> { requireArgs("radians", args, 1, 1); return new PyFloat(Math.toRadians(args.get(0).asDouble())); });
        mathMod.addFunc("degrees", (vm, args, kw) -> { requireArgs("degrees", args, 1, 1); return new PyFloat(Math.toDegrees(args.get(0).asDouble())); });
        mathMod.addFunc("clamp", (vm, args, kw) -> {
            requireArgs("clamp", args, 3, 3);
            double v = args.get(0).asDouble();
            double lo = args.get(1).asDouble();
            double hi = args.get(2).asDouble();
            return new PyFloat(Math.max(lo, Math.min(hi, v)));
        });
        mods.put("math", mathMod);

        // random module
        Random rng = new Random();
        PyModule randMod = new PyModule("random");
        randMod.addFunc("random", (vm, args, kw) -> new PyFloat(rng.nextDouble()));
        randMod.addFunc("randint", (vm, args, kw) -> {
            requireArgs("randint", args, 2, 2);
            long a = args.get(0).asInt();
            long b = args.get(1).asInt();
            if (b < a) throw new PyError("ValueError", "randint(a, b) requer a <= b");
            return new PyInt(a + (long) (rng.nextDouble() * (b - a + 1)));
        });
        randMod.addFunc("uniform", (vm, args, kw) -> {
            requireArgs("uniform", args, 2, 2);
            double a = args.get(0).asDouble();
            double b = args.get(1).asDouble();
            return new PyFloat(a + rng.nextDouble() * (b - a));
        });
        randMod.addFunc("choice", (vm, args, kw) -> {
            requireArgs("choice", args, 1, 1);
            List<PyValue> items = new ArrayList<>();
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) items.add(it.next());
            if (items.isEmpty()) throw new PyError("IndexError", "choice() em sequencia vazia");
            return items.get(rng.nextInt(items.size()));
        });
        randMod.addFunc("shuffle", (vm, args, kw) -> {
            requireArgs("shuffle", args, 1, 1);
            if (!(args.get(0) instanceof PyList list)) throw new PyError("TypeError", "shuffle() espera uma lista");
            Collections.shuffle(list.items, rng);
            return PyNone.INSTANCE;
        });
        randMod.addFunc("seed", (vm, args, kw) -> {
            if (!args.isEmpty()) rng.setSeed(args.get(0).asInt());
            return PyNone.INSTANCE;
        });
        mods.put("random", randMod);

        return mods;
    }

    public static void requireArgs(String name, List<PyValue> args, int min, int max) {
        if (args.size() < min || args.size() > max) {
            if (min == max) {
                throw new PyError("TypeError", name + "() espera " + min + " argumento(s), recebeu " + args.size());
            }
            throw new PyError("TypeError", name + "() espera entre " + min + " e " + max + " argumentos, recebeu " + args.size());
        }
    }

    private static List<PyValue> collectVarOrIterable(String name, List<PyValue> args) {
        if (args.isEmpty()) throw new PyError("TypeError", name + "() espera ao menos 1 argumento");
        if (args.size() == 1) {
            List<PyValue> out = new ArrayList<>();
            PyIterator it = args.get(0).iterate();
            while (it.hasNext()) out.add(it.next());
            return out;
        }
        return args;
    }
}
