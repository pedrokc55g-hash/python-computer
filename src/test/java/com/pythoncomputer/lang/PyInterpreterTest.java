package com.pythoncomputer.lang;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PyInterpreterTest {

    private static class MockHost implements PyHost {
        final List<String> output = new ArrayList<>();
        final Map<String, String> files = new HashMap<>();
        long ticks = 0;

        @Override public void print(String text) { output.add(text); }
        @Override public long getGameTicks() { return ticks; }
        @Override public Map<String, PyValue.PyModule> getExtraModules() { return Map.of(); }
        @Override public String readFile(String path) { return files.get(path); }
        @Override public void writeFile(String path, String content) { files.put(path, content); }
        @Override public boolean fileExists(String path) { return files.containsKey(path); }
    }

    private List<String> runProgram(String code) {
        MockHost host = new MockHost();
        PyVm vm = new PyVm(host);
        vm.start("test.py", code);
        int ticks = 0;
        while (vm.getState() == PyVm.State.RUNNING && ticks < 200) {
            host.ticks++;
            vm.tick(2000);
            ticks++;
        }
        assertEquals(PyVm.State.FINISHED, vm.getState(), "Program failed: " + vm.getLastError());
        return host.output;
    }

    @Test
    void testArithmeticAndFStrings() {
        List<String> out = runProgram("""
                x = 10
                y = 3
                print(f"sum={x + y}, div={x // y}, mod={x % y}, pow={2 ** 8}")
                print(f"pi={3.14159:.2f}")
                """);
        assertEquals(List.of("sum=13, div=3, mod=1, pow=256", "pi=3.14"), out);
    }

    @Test
    void testFunctionsRecursionAndDefaults() {
        List<String> out = runProgram("""
                def fib(n):
                    if n <= 1:
                        return n
                    return fib(n - 1) + fib(n - 2)

                def greet(name, prefix="Ola"):
                    return f"{prefix}, {name}!"

                print(fib(8))
                print(greet("Steve"))
                print(greet("Alex", prefix="Oi"))
                """);
        assertEquals(List.of("21", "Ola, Steve!", "Oi, Alex!"), out);
    }

    @Test
    void testClassesAndMethods() {
        List<String> out = runProgram("""
                class Counter:
                    def __init__(self, start=0):
                        self.val = start

                    def inc(self, step=1):
                        self.val += step
                        return self.val

                c = Counter(10)
                print(c.inc())
                print(c.inc(5))
                """);
        assertEquals(List.of("11", "16"), out);
    }

    @Test
    void testLoopsComprehensionsAndSlicing() {
        List<String> out = runProgram("""
                nums = [x * 2 for x in range(6) if x % 2 == 0]
                print(nums)
                print(nums[::-1])
                total = 0
                for i, v in enumerate(nums):
                    if i == 2:
                        break
                    total += v
                print(total)
                """);
        assertEquals(List.of("[0, 4, 8]", "[8, 4, 0]", "4"), out);
    }

    @Test
    void testTryExcept() {
        List<String> out = runProgram("""
                try:
                    x = 1 / 0
                except Exception as err:
                    print("caught")
                print("after")
                """);
        assertEquals(List.of("caught", "after"), out);
    }

    @Test
    void testSleepSuspensionAcrossTicks() {
        MockHost host = new MockHost();
        PyVm vm = new PyVm(host);
        vm.start("sleep.py", """
                import time
                print("start")
                time.sleep(0.25)
                print("done")
                """);
        // Tick 1: prints "start", hits sleep(0.25s = 5 ticks)
        vm.tick(2000);
        assertEquals(List.of("start"), host.output);
        assertEquals(PyVm.State.RUNNING, vm.getState());

        // Advance 4 more ticks -> still sleeping
        for (int i = 0; i < 4; i++) {
            vm.tick(2000);
        }
        assertEquals(List.of("start"), host.output);

        // Next tick wakes up and finishes
        vm.tick(2000);
        assertEquals(List.of("start", "done"), host.output);
        assertEquals(PyVm.State.FINISHED, vm.getState());
    }

    @Test
    void testInfiniteLoopRespectsInstructionBudget() {
        MockHost host = new MockHost();
        PyVm vm = new PyVm(host);
        vm.start("loop.py", """
                i = 0
                while True:
                    i += 1
                """);
        // Should pause gracefully after 200 instructions instead of hanging
        assertEquals(PyVm.State.RUNNING, vm.tick(200));
        vm.stop();
        assertEquals(PyVm.State.STOPPED, vm.getState());
    }

    @Test
    void testImportFromVirtualFile() {
        MockHost host = new MockHost();
        host.files.put("lib/calc.py", """
                def double(n):
                    return n * 2
                """);
        PyVm vm = new PyVm(host);
        vm.start("main.py", """
                from lib.calc import double
                print(double(21))
                """);
        vm.tick(2000);
        assertEquals(PyVm.State.FINISHED, vm.getState());
        assertEquals(List.of("42"), host.output);
    }

    @Test
    void testAutocompleteModuleAndLocals() {
        String code = """
                import monitor as mon
                def piscar(vezes):
                    pass
                mon.cl""";
        PyAutocomplete.Result res = PyAutocomplete.complete(code, code.length());
        assertTrue(res.items().stream().anyMatch(it -> it.label().equals("clear")));

        String code2 = """
                def piscar(vezes):
                    pass
                pis""";
        PyAutocomplete.Result res2 = PyAutocomplete.complete(code2, code2.length());
        assertTrue(res2.items().stream().anyMatch(it -> it.label().equals("piscar")));
    }

    @Test
    void testSmartAutocompleteCursorOffsets() {
        PyAutocomplete.Result printRes = PyAutocomplete.complete("pri", 3);
        PyAutocomplete.Item printItem = printRes.items().stream()
                .filter(i -> i.label().equals("print")).findFirst().orElseThrow();
        assertEquals("print()", printItem.insertText());
        assertEquals(6, printItem.cursorOffset()); // inside ()

        PyAutocomplete.Result defRes = PyAutocomplete.complete("de", 2);
        PyAutocomplete.Item defItem = defRes.items().stream()
                .filter(i -> i.label().equals("def")).findFirst().orElseThrow();
        assertEquals("def ():", defItem.insertText());
        assertEquals(4, defItem.cursorOffset()); // right before (

        PyAutocomplete.Result clsRes = PyAutocomplete.complete("cla", 3);
        PyAutocomplete.Item clsItem = clsRes.items().stream()
                .filter(i -> i.label().equals("class")).findFirst().orElseThrow();
        assertEquals("class :", clsItem.insertText());
        assertEquals(6, clsItem.cursorOffset()); // right before :

        PyAutocomplete.Result ifRes = PyAutocomplete.complete("if", 2);
        PyAutocomplete.Item ifItem = ifRes.items().stream()
                .filter(i -> i.label().equals("if")).findFirst().orElseThrow();
        assertEquals("if ():", ifItem.insertText());
        assertEquals(4, ifItem.cursorOffset()); // inside ()
    }

    @Test
    void testLiveDiagnosticsErrorsAndUnusedWarnings() {
        // Empty condition in if (): -> ERROR
        List<PyDiagnostics.Diagnostic> emptyIf = PyDiagnostics.analyze("""
                if ():
                    print("oi")
                """);
        assertTrue(emptyIf.stream().anyMatch(d -> d.severity() == PyDiagnostics.Severity.ERROR && d.line() == 1));

        // Unused variable -> WARNING; used or exported in __all__ -> no warning
        List<PyDiagnostics.Diagnostic> unused = PyDiagnostics.analyze("""
                __all__ = ["exportada"]
                exportada = 1
                nao_usada = 42
                usada = 10
                print(usada)
                """);
        assertEquals(1, unused.size());
        assertEquals(PyDiagnostics.Severity.WARNING, unused.get(0).severity());
        assertEquals(3, unused.get(0).line());
        assertTrue(unused.get(0).message().contains("nao_usada"));
    }

    @Test
    void testCrossFileImportAutocompleteAndClassMembers() {
        Map<String, String> project = Map.of(
                "arquivoa.py", """
                        VERSAO = 1
                        def somar(a, b):
                            return a + b

                        class Robo:
                            def __init__(self, nome):
                                self.nome = nome
                                self.bateria = 100

                            def andar(self, passos):
                                return passos
                        """,
                "pasta/utils.py", """
                        def dobro(x):
                            return x * 2
                        """
        );

        // 1. "from " -> suggests arquivoa, pasta, pasta.utils
        String c1 = "from ";
        PyAutocomplete.Result r1 = PyAutocomplete.complete(c1, c1.length(), project);
        assertTrue(r1.items().stream().anyMatch(i -> i.label().equals("arquivoa")));
        assertTrue(r1.items().stream().anyMatch(i -> i.label().equals("pasta")));

        // 2. "from pasta." -> suggests utils
        String c2 = "from pasta.";
        PyAutocomplete.Result r2 = PyAutocomplete.complete(c2, c2.length(), project);
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("utils")));

        // 3. "from arquivoa import " -> suggests VERSAO, somar, Robo WITHOUT parentheses
        String c3 = "from arquivoa import ";
        PyAutocomplete.Result r3 = PyAutocomplete.complete(c3, c3.length(), project);
        assertTrue(r3.items().stream().anyMatch(i -> i.label().equals("somar") && i.insertText().equals("somar")));
        assertTrue(r3.items().stream().anyMatch(i -> i.label().equals("Robo") && i.insertText().equals("Robo")));
        assertTrue(r3.items().stream().anyMatch(i -> i.label().equals("VERSAO") && i.insertText().equals("VERSAO")));

        // 4. Instance of imported class -> suggests methods (andar) & properties (nome, bateria)
        String c4 = """
                from arquivoa import Robo
                r = Robo("R2")
                r.""";
        PyAutocomplete.Result r4 = PyAutocomplete.complete(c4, c4.length(), project);
        assertTrue(r4.items().stream().anyMatch(i -> i.label().equals("andar") && i.insertText().equals("andar()")));
        assertTrue(r4.items().stream().anyMatch(i -> i.label().equals("nome")));
        assertTrue(r4.items().stream().anyMatch(i -> i.label().equals("bateria")));
    }

    @Test
    void testDottedPackageImportExecution() {
        MockHost host = new MockHost();
        host.files.put("lib/calc.py", """
                def triplo(n):
                    return n * 3
                """);
        PyVm vm = new PyVm(host);
        vm.start("main.py", """
                import lib.calc
                print(lib.calc.triplo(7))
                """);
        vm.tick(2000);
        assertEquals(PyVm.State.FINISHED, vm.getState(), "Error: " + vm.getLastError());
        assertEquals(List.of("21"), host.output);
    }

    @Test
    void testJsonValidationAndPrettyPrint() {
        String pretty = JsonSupport.prettyPrint("{\"nome\":\"Steve\",\"itens\":[1,2,3],\"ativo\":true}");
        assertNotNull(pretty);
        assertTrue(pretty.contains("    \"nome\": \"Steve\","));
        assertTrue(JsonSupport.validate(pretty).isEmpty());

        List<PyDiagnostics.Diagnostic> bad = JsonSupport.validate("{\"nome\": }");
        assertEquals(1, bad.size());
        assertEquals(PyDiagnostics.Severity.ERROR, bad.get(0).severity());
    }

    @Test
    void testWirelessAutocomplete() {
        String c1 = "import wireless\nwireless.";
        PyAutocomplete.Result r1 = PyAutocomplete.complete(c1, c1.length());
        assertTrue(r1.items().stream().anyMatch(i -> i.label().equals("redstone_relay")));

        String c2 = "from wireless import redstone_relay\nr = redstone_relay(\"porta\")\nr.";
        PyAutocomplete.Result r2 = PyAutocomplete.complete(c2, c2.length());
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("is_online")));
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("get_signal")));
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("get_value_of_signal")));
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("set_signal")));
    }

    @Test
    void testWirelessRedstoneRelayExecution() {
        final int[] relayOut = {0};
        final int relayIn = 11;
        MockHost host = new MockHost() {
            @Override
            public Map<String, PyValue.PyModule> getExtraModules() {
                PyValue.PyModule w = new PyValue.PyModule("wireless");
                Map<String, PyValue> members = new java.util.LinkedHashMap<>();
                members.put("__init__", new PyValue.PyNativeFunction("init", (vm, args, kw) -> {
                    String name = args.get(1).asString();
                    if (!"porta".equals(name)) {
                        throw new PyError("ValueError", "Conexao nao encontrada: " + name);
                    }
                    return PyValue.PyNone.INSTANCE;
                }));
                members.put("is_online", new PyValue.PyNativeFunction("is_online", (vm, args, kw) -> PyValue.PyBool.TRUE));
                members.put("get_signal", new PyValue.PyNativeFunction("get_signal", (vm, args, kw) -> PyValue.PyBool.of(relayIn > 0)));
                members.put("get_value_of_signal", new PyValue.PyNativeFunction("get_value_of_signal", (vm, args, kw) -> new PyValue.PyInt(relayIn)));
                members.put("set_signal", new PyValue.PyNativeFunction("set_signal", (vm, args, kw) -> {
                    relayOut[0] = args.size() == 2 ? (int) args.get(1).asInt() : 15;
                    return PyValue.PyNone.INSTANCE;
                }));
                w.addValue("redstone_relay", new PyValue.PyClass("redstone_relay", members));
                return Map.of("wireless", w);
            }
        };

        PyVm vm = new PyVm(host);
        vm.start("w.py", """
                from wireless import redstone_relay
                r = redstone_relay("porta")
                print(r.is_online(), r.get_signal(), r.get_value_of_signal())
                r.set_signal()
                """);
        vm.tick(2000);
        assertEquals(PyVm.State.FINISHED, vm.getState(), "Error: " + vm.getLastError());
        assertEquals(List.of("True True 11"), host.output);
        assertEquals(15, relayOut[0]);

        // Unknown connection name must error
        PyVm vm2 = new PyVm(host);
        vm2.start("bad.py", """
                import wireless
                r = wireless.redstone_relay("errado")
                """);
        vm2.tick(2000);
        assertEquals(PyVm.State.ERROR, vm2.getState());
    }

    @Test
    void testWirelessInventoryRelayAutocomplete() {
        String c1 = "import wireless\nwireless.";
        PyAutocomplete.Result r1 = PyAutocomplete.complete(c1, c1.length());
        assertTrue(r1.items().stream().anyMatch(i -> i.label().equals("inventory_relay")));

        String c2 = "from wireless import inventory_relay\nbau = inventory_relay(\"bau\")\nbau.";
        PyAutocomplete.Result r2 = PyAutocomplete.complete(c2, c2.length());
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("is_online")));
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("get_items")));
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("get_quantity")));
    }

    @Test
    void testWirelessEntityRelayAutocomplete() {
        String c1 = "import wireless\nwireless.";
        PyAutocomplete.Result r1 = PyAutocomplete.complete(c1, c1.length());
        assertTrue(r1.items().stream().anyMatch(i -> i.label().equals("entity_relay")));

        String c2 = "from wireless import entity_relay\ns = entity_relay(\"radar\")\ns.";
        PyAutocomplete.Result r2 = PyAutocomplete.complete(c2, c2.length());
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("is_online")));
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("get_entities")));
        assertTrue(r2.items().stream().anyMatch(i -> i.label().equals("get_entitie")));
    }
}
