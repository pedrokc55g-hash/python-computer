package com.pythoncomputer.lang;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Context-aware Python autocomplete engine used by the in-game IDE.
 * Supports local symbols, cross-file imports (`from mod import ...`, `import pkg.mod`),
 * and class method/property inference (`obj = MyClass()` -> `obj.`).
 */
public final class PyAutocomplete {
    public enum Kind {
        KEYWORD, BUILTIN, MODULE, METHOD, FUNCTION, VARIABLE, PROPERTY
    }

    public record Item(String label, String insertText, int cursorOffset, Kind kind, String signature, String description) {
        public Item(String label, String insertText, Kind kind, String signature, String description) {
            this(label, insertText, insertText.length(), kind, signature, description);
        }
    }

    public record Result(int replaceStart, int replaceEnd, List<Item> items) {}

    private static final List<Item> KEYWORDS = List.of(
            kw("def", "def ():", 4, "Define uma funcao"),
            kw("class", "class :", 6, "Define uma classe"),
            kw("if", "if ():", 4, "Condicional if"),
            kw("elif", "elif ():", 6, "Condicional senao-se"),
            kw("else", "else:\n    ", 10, "Bloco senao"),
            kw("while", "while ():", 7, "Laco enquanto"),
            kw("for", "for ", "Laco para cada item"),
            kw("in", "in ", "Operador de pertinencia / iteracao"),
            kw("return", "return ", "Retorna valor da funcao"),
            kw("import", "import ", "Importa um modulo"),
            kw("from", "from ", "Importa simbolos de um modulo"),
            kw("as", "as ", "Define um apelido"),
            kw("break", "break", "Interrompe o laco"),
            kw("continue", "continue", "Pula para a proxima iteracao"),
            kw("pass", "pass", "Instrucao vazia"),
            kw("True", "True", "Booleano verdadeiro"),
            kw("False", "False", "Booleano falso"),
            kw("None", "None", "Valor nulo"),
            kw("and", "and ", "Operador logico E"),
            kw("or", "or ", "Operador logico OU"),
            kw("not", "not ", "Negacao logica"),
            kw("try", "try:\n    ", 9, "Inicia bloco protegido"),
            kw("except", "except ", "Captura excecao"),
            kw("finally", "finally:\n    ", 13, "Executa sempre ao final"),
            kw("global", "global ", "Declara variavel global"),
            kw("lambda", "lambda ", "Funcao anonima")
    );

    private static final List<Item> BUILTINS = List.of(
            bi("print", "print(", "print(*args)", "Escreve no console da IDE"),
            bi("range", "range(", "range(start, stop[, step])", "Gera sequencia de numeros"),
            bi("len", "len(", "len(obj)", "Retorna o tamanho de uma colecao ou texto"),
            bi("str", "str(", "str(x)", "Converte para texto"),
            bi("int", "int(", "int(x)", "Converte para inteiro"),
            bi("float", "float(", "float(x)", "Converte para numero decimal"),
            bi("bool", "bool(", "bool(x)", "Converte para booleano"),
            bi("type", "type(", "type(x)", "Retorna o tipo do valor"),
            bi("abs", "abs(", "abs(x)", "Valor absoluto"),
            bi("round", "round(", "round(x[, n])", "Arredonda um numero"),
            bi("min", "min(", "min(a, b, ...)", "Menor valor"),
            bi("max", "max(", "max(a, b, ...)", "Maior valor"),
            bi("sum", "sum(", "sum(iterable)", "Soma dos elementos"),
            bi("list", "list(", "list(iterable)", "Cria uma lista"),
            bi("dict", "dict(", "dict()", "Cria um dicionario"),
            bi("tuple", "tuple(", "tuple(iterable)", "Cria uma tupla"),
            bi("sorted", "sorted(", "sorted(iterable)", "Retorna lista ordenada"),
            bi("reversed", "reversed(", "reversed(iterable)", "Retorna lista invertida"),
            bi("enumerate", "enumerate(", "enumerate(iterable)", "Retorna pares (indice, valor)"),
            bi("zip", "zip(", "zip(a, b, ...)", "Combina iteraveis em tuplas"),
            bi("open", "open(", "open(path, mode='r')", "Abre um arquivo do disco")
    );

    private static final List<Item> MODULES = List.of(
            mod("computer", "API do computador (energia, tempo, posicao)"),
            mod("monitor", "Controla o bloco Monitor adjacente"),
            mod("disk", "Le e grava arquivos no Drive de Disco adjacente"),
            mod("redstone", "Le e envia sinais de Redstone nos 6 lados"),
            mod("wireless", "Comunicacao sem fio via Signal IO e Relays"),
            mod("time", "Funcoes de pausa (sleep) e relogio"),
            mod("math", "Funcoes matematicas (sin, cos, sqrt, pi...)"),
            mod("random", "Geracao de numeros aleatorios")
    );

    private static final Map<String, List<Item>> MODULE_MEMBERS = new LinkedHashMap<>();

    static {
        MODULE_MEMBERS.put("computer", List.of(
                fn("get_energy", "get_energy()", "get_energy() -> int", "Energia FE atual armazenada"),
                fn("get_max_energy", "get_max_energy()", "get_max_energy() -> int", "Capacidade maxima de FE"),
                fn("get_energy_percent", "get_energy_percent()", "get_energy_percent() -> float", "Porcentagem de energia (0-100)"),
                fn("get_pos", "get_pos()", "get_pos() -> (x, y, z)", "Coordenadas do computador no mundo"),
                fn("get_time", "get_time()", "get_time() -> int", "Hora atual do dia no mundo (0-24000)"),
                fn("has_monitor", "has_monitor()", "has_monitor() -> bool", "Verifica se ha um Monitor conectado"),
                fn("has_disk", "has_disk()", "has_disk() -> bool", "Verifica se ha um Disco inserido no Drive")
        ));

        MODULE_MEMBERS.put("monitor", List.of(
                fn("is_connected", "is_connected()", "is_connected() -> bool", "True se houver um Monitor adjacente"),
                fn("clear", "clear()", "clear()", "Limpa a tela do monitor"),
                fn("write", "write(", "write(text)", "Escreve texto na posicao atual do cursor"),
                fn("writeln", "writeln(", "writeln(text='')", "Escreve texto e pula para a proxima linha"),
                fn("set_cursor", "set_cursor(", "set_cursor(x, y)", "Move o cursor para coluna x e linha y"),
                fn("set_color", "set_color(", "set_color(color)", "Define cor do texto ('green', 'cyan', 0xFF00FF)"),
                fn("set_bg", "set_bg(", "set_bg(color)", "Define cor de fundo ('black', 'navy', 0x101820)"),
                fn("fill_rect", "fill_rect(", "fill_rect(x, y, w, h, color)", "Desenha um retangulo preenchido no monitor"),
                fn("get_size", "get_size()", "get_size() -> (w, h)", "Retorna largura e altura do monitor em caracteres")
        ));

        MODULE_MEMBERS.put("disk", List.of(
                fn("is_present", "is_present()", "is_present() -> bool", "True se houver Drive adjacente com Disco inserido"),
                fn("list", "list(", "list(path='') -> list", "Lista arquivos e pastas do disco"),
                fn("read", "read(", "read(path) -> str", "Le o conteudo de um arquivo no disco"),
                fn("write", "write(", "write(path, content)", "Grava conteudo em um arquivo no disco"),
                fn("delete", "delete(", "delete(path) -> bool", "Remove um arquivo ou pasta do disco"),
                fn("mkdir", "mkdir(", "mkdir(path)", "Cria uma pasta no disco"),
                fn("exists", "exists(", "exists(path) -> bool", "Verifica se o arquivo existe no disco"),
                fn("get_label", "get_label()", "get_label() -> str", "Retorna o nome/etiqueta do disco"),
                fn("set_label", "set_label(", "set_label(name)", "Define o nome/etiqueta do disco")
        ));

        MODULE_MEMBERS.put("redstone", List.of(
                fn("set_output", "set_output(", "set_output(side, level)", "Define sinal redstone (0-15) em front/back/left/right/top/bottom"),
                fn("get_output", "get_output(", "get_output(side) -> int", "Retorna sinal de saida atual no lado"),
                fn("get_input", "get_input(", "get_input(side) -> int", "Le intensidade de redstone recebida no lado (0-15)"),
                fn("clear", "clear()", "clear()", "Desliga todos os sinais de saida redstone")
        ));

        MODULE_MEMBERS.put("wireless", List.of(
                fn("redstone_relay", "redstone_relay(", "redstone_relay(name)", "Conecta a um Wireless Redstone Relay pelo nome"),
                fn("inventory_relay", "inventory_relay(", "inventory_relay(name)", "Conecta a um Wireless Inventory Relay pelo nome"),
                fn("entity_relay", "entity_relay(", "entity_relay(name, scan_radius=8)", "Conecta a um Wireless Entity Relay pelo nome (raio padrao 8, max 64)")
        ));

        MODULE_MEMBERS.put("time", List.of(
                fn("sleep", "sleep(", "sleep(seconds)", "Pausa o programa por N segundos sem travar o jogo"),
                fn("ticks", "ticks()", "ticks() -> int", "Total de ticks decorridos no mundo"),
                fn("clock", "clock()", "clock() -> float", "Tempo do mundo em segundos")
        ));

        MODULE_MEMBERS.put("math", List.of(
                prop("pi", "pi", "Constante pi (3.14159...)"),
                prop("e", "e", "Constante de Euler (2.71828...)"),
                prop("tau", "tau", "2 * pi"),
                fn("sin", "sin(", "sin(x)", "Seno em radianos"),
                fn("cos", "cos(", "cos(x)", "Cosseno em radianos"),
                fn("tan", "tan(", "tan(x)", "Tangente em radianos"),
                fn("sqrt", "sqrt(", "sqrt(x)", "Raiz quadrada"),
                fn("pow", "pow(", "pow(x, y)", "Potencia x^y"),
                fn("floor", "floor(", "floor(x)", "Arredonda para baixo"),
                fn("ceil", "ceil(", "ceil(x)", "Arredonda para cima"),
                fn("clamp", "clamp(", "clamp(v, lo, hi)", "Limita valor entre lo e hi"),
                fn("radians", "radians(", "radians(deg)", "Graus para radianos"),
                fn("degrees", "degrees(", "degrees(rad)", "Radianos para graus")
        ));

        MODULE_MEMBERS.put("random", List.of(
                fn("random", "random()", "random() -> float", "Float aleatorio entre 0.0 e 1.0"),
                fn("randint", "randint(", "randint(a, b) -> int", "Inteiro aleatorio entre a e b"),
                fn("uniform", "uniform(", "uniform(a, b) -> float", "Float aleatorio entre a e b"),
                fn("choice", "choice(", "choice(seq)", "Escolhe um item aleatorio"),
                fn("shuffle", "shuffle(", "shuffle(list)", "Embaralha uma lista")
        ));
    }

    private static final Map<String, List<Item>> BUILTIN_CLASS_MEMBERS = Map.of(
            "redstone_relay", List.of(
                    fn("is_online", "is_online()", "is_online() -> bool", "Verifica se o relay esta online e carregado"),
                    fn("get_signal", "get_signal()", "get_signal() -> bool", "Retorna True se houver redstone chegando no relay"),
                    fn("get_value_of_signal", "get_value_of_signal()", "get_value_of_signal() -> int", "Forca do sinal recebido (0 a 15)"),
                    fn("set_signal", "set_signal(", "set_signal(value=15)", "Emite sinal de redstone (0 a 15, padrao 15)")
            ),
            "inventory_relay", List.of(
                    fn("is_online", "is_online()", "is_online() -> bool", "Verifica se o relay esta online e carregado"),
                    fn("get_items", "get_items()", "get_items() -> list", "Lista dicionarios com nome, quantidade, durabilidade e encantamentos"),
                    fn("get_quantity", "get_quantity(", "get_quantity(id) -> int", "Quantidade total do item pelo ID do Minecraft (ex: 'minecraft:iron_ingot')")
            ),
            "entity_relay", List.of(
                    fn("is_online", "is_online()", "is_online() -> bool", "Verifica se o relay esta online e carregado"),
                    fn("get_entities", "get_entities()", "get_entities() -> list", "Lista dicionarios com name, id e quantidade (value) das criaturas por perto"),
                    fn("get_entitie", "get_entitie(", "get_entitie(id) -> int", "Quantidade de criaturas com aquele ID (ex: 'minecraft:creeper')")
            )
    );

    private static final List<Item> COMMON_METHODS = List.of(
            fn("append", "append(", "append(item)", "Adiciona item ao final da lista"),
            fn("pop", "pop(", "pop([index])", "Remove e retorna item da lista/dict"),
            fn("split", "split(", "split(sep=None)", "Divide string em lista"),
            fn("join", "join(", "join(iterable)", "Junta strings com separador"),
            fn("strip", "strip()", "strip()", "Remove espacos das extremidades"),
            fn("replace", "replace(", "replace(old, new)", "Substitui trechos da string"),
            fn("upper", "upper()", "upper()", "Converte texto para maiusculas"),
            fn("lower", "lower()", "lower()", "Converte texto para minusculas"),
            fn("startswith", "startswith(", "startswith(prefix)", "Verifica prefixo"),
            fn("endswith", "endswith(", "endswith(suffix)", "Verifica sufixo"),
            fn("keys", "keys()", "keys()", "Lista chaves do dicionario"),
            fn("values", "values()", "values()", "Lista valores do dicionario"),
            fn("items", "items()", "items()", "Lista pares (chave, valor)"),
            fn("get", "get(", "get(key, default=None)", "Busca chave com valor padrao")
    );

    private static final Pattern TOP_DEF_PATTERN = Pattern.compile("(?m)^def\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*\\(([^)]*)\\)");
    private static final Pattern TOP_CLASS_PATTERN = Pattern.compile("(?m)^class\\s+([A-Za-z_][A-Za-z0-9_]*)");
    private static final Pattern TOP_ASSIGN_PATTERN = Pattern.compile("(?m)^([A-Za-z_][A-Za-z0-9_]*)\\s*=");

    private static final Pattern ANY_DEF_PATTERN = Pattern.compile("(?m)^\\s*def\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*\\(([^)]*)\\)");
    private static final Pattern ANY_CLASS_PATTERN = Pattern.compile("(?m)^\\s*class\\s+([A-Za-z_][A-Za-z0-9_]*)");
    private static final Pattern ANY_ASSIGN_PATTERN = Pattern.compile("(?m)^\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*=");

    private static final Pattern IMPORT_PATTERN = Pattern.compile("(?m)^\\s*import\\s+([A-Za-z0-9_.]+)(?:\\s+as\\s+([A-Za-z_][A-Za-z0-9_]*))?");
    private static final Pattern FROM_IMPORT_LINE_PATTERN = Pattern.compile("^\\s*from\\s+([A-Za-z0-9_.]+)\\s+import\\s+(.*)$");
    private static final Pattern FROM_IMPORT_FULL_PATTERN = Pattern.compile("(?m)^\\s*from\\s+([A-Za-z0-9_.]+)\\s+import\\s+([^\\n]+)");
    private static final Pattern SELF_PROP_PATTERN = Pattern.compile("(?m)self\\.([A-Za-z_][A-Za-z0-9_]*)\\s*=");
    private static final Pattern INST_ASSIGN_PATTERN = Pattern.compile("(?m)^\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*=\\s*(?:([A-Za-z_][A-Za-z0-9_]*)\\.)?([A-Za-z_][A-Za-z0-9_]*)\\s*\\(");

    private PyAutocomplete() {}

    public static Result complete(String source, int cursorOffset) {
        return complete(source, cursorOffset, Map.of());
    }

    public static Result complete(String source, int cursorOffset, Map<String, String> projectFiles) {
        if (source == null) source = "";
        if (projectFiles == null) projectFiles = Map.of();
        int pos = Math.max(0, Math.min(cursorOffset, source.length()));

        // Find current word prefix
        int wordStart = pos;
        while (wordStart > 0 && isIdentChar(source.charAt(wordStart - 1))) {
            wordStart--;
        }
        String prefix = source.substring(wordStart, pos);

        int lineStart = source.lastIndexOf('\n', Math.max(0, wordStart - 1)) + 1;
        String lineUpToWord = source.substring(lineStart, wordStart);

        // 1. "from <module> import <prefix>"
        Matcher fromImpM = FROM_IMPORT_LINE_PATTERN.matcher(lineUpToWord);
        if (fromImpM.matches()) {
            String modName = fromImpM.group(1);
            List<Item> exported = stripParensForImport(getImportableSymbols(modName, projectFiles));
            return new Result(wordStart, pos, filterAndSort(exported, prefix));
        }

        // 2. "from <pkg>.<prefix>" or "import <pkg>.<prefix>"
        String trimmedBefore = lineUpToWord.trim();
        if (trimmedBefore.equals("from") || trimmedBefore.equals("import")
                || trimmedBefore.startsWith("from ") || trimmedBefore.startsWith("import ")) {
            String afterKw = (trimmedBefore.equals("from") || trimmedBefore.equals("import"))
                    ? ""
                    : (trimmedBefore.startsWith("from ") ? trimmedBefore.substring(5).trim() : trimmedBefore.substring(7).trim());
            if (afterKw.isEmpty()) {
                return new Result(wordStart, pos, filterAndSort(listRootModulesAndFolders(projectFiles), prefix));
            }
            if (afterKw.endsWith(".")) {
                String pkg = afterKw.substring(0, afterKw.length() - 1);
                return new Result(wordStart, pos, filterAndSort(listPackageChildren(pkg, projectFiles), prefix));
            }
        }

        // 3. Dot completion: "obj.<prefix>"
        if (wordStart > 0 && source.charAt(wordStart - 1) == '.') {
            int dotPos = wordStart - 1;
            int objEnd = dotPos;
            int objStart = objEnd;
            while (objStart > 0 && isIdentChar(source.charAt(objStart - 1))) {
                objStart--;
            }
            String objName = source.substring(objStart, objEnd);

            // Check chained "mod.obj."
            String parentMod = null;
            if (objStart > 0 && source.charAt(objStart - 1) == '.') {
                int pEnd = objStart - 1;
                int pStart = pEnd;
                while (pStart > 0 && isIdentChar(source.charAt(pStart - 1))) pStart--;
                if (pStart < pEnd) parentMod = source.substring(pStart, pEnd);
            }

            List<Item> dotCandidates = resolveDotMembers(source, objName, parentMod, projectFiles);
            return new Result(wordStart, pos, filterAndSort(dotCandidates, prefix));
        }

        // 4. General completion: local + imported symbols + modules + builtins + keywords
        List<Item> all = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        for (Item local : extractLocalSymbols(source)) {
            if (seen.add(local.label())) all.add(local);
        }
        for (Item imp : extractImportedSymbolsIntoScope(source, projectFiles)) {
            if (seen.add(imp.label())) all.add(imp);
        }
        for (Item m : MODULES) {
            if (seen.add(m.label())) all.add(m);
        }
        for (Item modItem : listProjectModulesFlat(projectFiles)) {
            if (seen.add(modItem.label())) all.add(modItem);
        }
        for (Item bi : BUILTINS) {
            if (seen.add(bi.label())) all.add(bi);
        }
        for (Item kw : KEYWORDS) {
            if (seen.add(kw.label())) all.add(kw);
        }

        return new Result(wordStart, pos, filterAndSort(all, prefix));
    }

    // ==================== CROSS-FILE & CLASS RESOLUTION ====================

    private static List<Item> resolveDotMembers(String source, String objName, String parentMod, Map<String, String> projectFiles) {
        // A. Builtin module (or alias)
        String resolvedMod = resolveImportAlias(source, objName);
        if (MODULE_MEMBERS.containsKey(resolvedMod)) {
            return MODULE_MEMBERS.get(resolvedMod);
        }

        // B. Project .py module imported via `import foo` or `import pkg.foo as f`
        String modSource = findModuleSource(resolvedMod, projectFiles);
        if (modSource != null) {
            return extractModuleTopLevelSymbols(modSource, true);
        }

        // C. Dotted package folder: `import pkg.mod` -> `pkg.` shows `mod`
        List<Item> pkgChildren = listPackageChildren(resolvedMod, projectFiles);
        if (!pkgChildren.isEmpty()) {
            return pkgChildren;
        }

        // D. `mod.ClassName.` or `ClassName.` -> class members
        if (parentMod != null) {
            String pSrc = findModuleSource(resolveImportAlias(source, parentMod), projectFiles);
            if (pSrc != null) {
                List<Item> clsMembers = extractClassMembers(pSrc, objName);
                if (!clsMembers.isEmpty()) return clsMembers;
            }
        }
        List<Item> localCls = extractClassMembers(source, objName);
        if (!localCls.isEmpty()) return localCls;

        // E. Instance variable: `x = ClassName(...)` or `x = mod.ClassName(...)` -> `x.`
        List<Item> instMembers = resolveInstanceMembers(source, objName, projectFiles);
        if (!instMembers.isEmpty()) {
            return instMembers;
        }

        return COMMON_METHODS;
    }

    private static List<Item> resolveInstanceMembers(String source, String varName, Map<String, String> projectFiles) {
        String className = null;
        String qualifier = null;
        Matcher m = INST_ASSIGN_PATTERN.matcher(source);
        while (m.find()) {
            if (m.group(1).equals(varName)) {
                qualifier = m.group(2);
                className = m.group(3);
            }
        }
        if (className == null) return List.of();

        // 1. If qualified: `obj = mod.ClassName()`
        if (qualifier != null) {
            String resolvedQual = resolveImportAlias(source, qualifier);
            if ("wireless".equals(resolvedQual) && BUILTIN_CLASS_MEMBERS.containsKey(className)) {
                return BUILTIN_CLASS_MEMBERS.get(className);
            }
            String modSource = findModuleSource(resolvedQual, projectFiles);
            if (modSource != null) {
                return extractClassMembers(modSource, className);
            }
        }

        // 1b. Native class imported directly (`from wireless import redstone_relay`)
        if (BUILTIN_CLASS_MEMBERS.containsKey(className)) {
            return BUILTIN_CLASS_MEMBERS.get(className);
        }

        // 2. Class defined in current file
        List<Item> local = extractClassMembers(source, className);
        if (!local.isEmpty()) return local;

        // 3. Class imported via `from mod import ClassName` or `from mod import *`
        String importedFrom = findClassOriginModule(source, className);
        if (importedFrom != null) {
            String modSrc = findModuleSource(importedFrom, projectFiles);
            if (modSrc != null) {
                return extractClassMembers(modSrc, className);
            }
        }

        // Fallback: scan all project files if imported with `from ... import *`
        for (String fileSrc : projectFiles.values()) {
            List<Item> found = extractClassMembers(fileSrc, className);
            if (!found.isEmpty()) return found;
        }
        return List.of();
    }

    private static String findClassOriginModule(String source, String className) {
        Matcher m = FROM_IMPORT_FULL_PATTERN.matcher(source);
        while (m.find()) {
            String mod = m.group(1);
            String itemsPart = m.group(2).replace("(", "").replace(")", "");
            for (String raw : itemsPart.split(",")) {
                String clean = raw.trim();
                if (clean.equals("*")) return mod;
                String[] asParts = clean.split("\\s+as\\s+");
                String orig = asParts[0].trim();
                String alias = asParts.length > 1 ? asParts[1].trim() : orig;
                if (alias.equals(className)) return mod;
            }
        }
        return null;
    }

    private static List<Item> extractClassMembers(String source, String className) {
        String classBody = extractClassBody(source, className);
        if (classBody == null) return List.of();

        List<Item> members = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        // Methods
        Matcher defM = ANY_DEF_PATTERN.matcher(classBody);
        while (defM.find()) {
            String name = defM.group(1);
            if (name.startsWith("__") && name.endsWith("__")) continue;
            String rawParams = defM.group(2).trim();
            String displayParams = stripSelfParam(rawParams);
            String insert = name + "()";
            int cursorPos = displayParams.isEmpty() ? insert.length() : insert.length() - 1;
            if (seen.add(name)) {
                members.add(new Item(name, insert, cursorPos, Kind.METHOD,
                        name + "(" + displayParams + ")", "Metodo de " + className));
            }
        }

        // Properties (`self.foo = ...`)
        Matcher propM = SELF_PROP_PATTERN.matcher(classBody);
        while (propM.find()) {
            String propName = propM.group(1);
            if (seen.add(propName)) {
                members.add(new Item(propName, propName, propName.length(), Kind.PROPERTY,
                        className + "." + propName, "Propriedade de " + className));
            }
        }
        return members;
    }

    private static String stripSelfParam(String params) {
        if (params.isEmpty()) return "";
        String[] parts = params.split(",");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (i == 0 && p.equals("self")) continue;
            if (!p.isEmpty()) out.add(p);
        }
        return String.join(", ", out);
    }

    private static String extractClassBody(String source, String className) {
        String[] lines = source.replace("\r\n", "\n").split("\n", -1);
        Pattern hdr = Pattern.compile("^(\\s*)class\\s+" + Pattern.quote(className) + "\\b.*:");
        for (int i = 0; i < lines.length; i++) {
            Matcher m = hdr.matcher(lines[i]);
            if (m.find()) {
                int baseIndent = m.group(1).length();
                StringBuilder body = new StringBuilder();
                for (int j = i + 1; j < lines.length; j++) {
                    String l = lines[j];
                    if (l.isBlank()) {
                        body.append('\n');
                        continue;
                    }
                    int ind = 0;
                    while (ind < l.length() && l.charAt(ind) == ' ') ind++;
                    if (ind <= baseIndent) break;
                    body.append(l).append('\n');
                }
                return body.toString();
            }
        }
        return null;
    }

    private static List<Item> stripParensForImport(List<Item> items) {
        List<Item> out = new ArrayList<>(items.size());
        for (Item it : items) {
            out.add(new Item(it.label(), it.label(), it.label().length(), it.kind(), it.signature(), it.description()));
        }
        return out;
    }

    private static List<Item> getImportableSymbols(String modName, Map<String, String> projectFiles) {
        if (MODULE_MEMBERS.containsKey(modName)) {
            return MODULE_MEMBERS.get(modName);
        }
        String modSource = findModuleSource(modName, projectFiles);
        if (modSource != null) {
            return extractModuleTopLevelSymbols(modSource, false);
        }
        return List.of();
    }

    private static List<Item> extractImportedSymbolsIntoScope(String source, Map<String, String> projectFiles) {
        List<Item> out = new ArrayList<>();

        // `import foo` / `import pkg.foo as f` -> bind name into scope
        Matcher impM = IMPORT_PATTERN.matcher(source);
        while (impM.find()) {
            String modName = impM.group(1);
            String alias = impM.group(2);
            String bound = alias != null ? alias : modName.split("\\.")[0];
            if (!MODULE_MEMBERS.containsKey(bound)) {
                out.add(mod(bound, "Modulo importado (" + modName + ")"));
            }
        }

        // `from foo import bar, Baz as B` -> bind imported functions/classes/vars
        Matcher fromM = FROM_IMPORT_FULL_PATTERN.matcher(source);
        while (fromM.find()) {
            String modName = fromM.group(1);
            String itemsPart = fromM.group(2).replace("(", "").replace(")", "");
            List<Item> symbols = getImportableSymbols(modName, projectFiles);
            Map<String, Item> byName = new LinkedHashMap<>();
            for (Item it : symbols) byName.put(it.label(), it);

            for (String raw : itemsPart.split(",")) {
                String clean = raw.trim();
                if (clean.isEmpty()) continue;
                if (clean.equals("*")) {
                    out.addAll(symbols);
                    continue;
                }
                String[] asParts = clean.split("\\s+as\\s+");
                String orig = asParts[0].trim();
                String alias = asParts.length > 1 ? asParts[1].trim() : orig;
                Item found = byName.get(orig);
                if (found != null) {
                    if (alias.equals(orig)) {
                        out.add(found);
                    } else {
                        String newInsert = found.insertText().replaceFirst("^" + Pattern.quote(orig), alias);
                        int diff = newInsert.length() - found.insertText().length();
                        out.add(new Item(alias, newInsert, Math.max(0, found.cursorOffset() + diff),
                                found.kind(), found.signature(), found.description()));
                    }
                }
            }
        }
        return out;
    }

    private static String findModuleSource(String modName, Map<String, String> projectFiles) {
        if (modName == null || modName.isEmpty()) return null;
        String relPath = modName.replace('.', '/') + ".py";
        return projectFiles.get(relPath);
    }

    private static List<Item> listRootModulesAndFolders(Map<String, String> projectFiles) {
        List<Item> out = new ArrayList<>(MODULES);
        Set<String> seen = new LinkedHashSet<>();
        for (Item m : MODULES) seen.add(m.label());

        for (String path : projectFiles.keySet()) {
            if (!path.endsWith(".py")) continue;
            int slash = path.indexOf('/');
            if (slash < 0) {
                String name = path.substring(0, path.length() - 3);
                if (seen.add(name)) out.add(mod(name, "Arquivo " + path));
            } else {
                String folder = path.substring(0, slash);
                if (seen.add(folder)) out.add(mod(folder, "Pasta " + folder + "/"));
                String dotted = path.substring(0, path.length() - 3).replace('/', '.');
                if (seen.add(dotted)) out.add(mod(dotted, "Arquivo " + path));
            }
        }
        return out;
    }

    private static List<Item> listPackageChildren(String pkg, Map<String, String> projectFiles) {
        String prefix = pkg.replace('.', '/') + "/";
        List<Item> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String path : projectFiles.keySet()) {
            if (!path.startsWith(prefix) || !path.endsWith(".py")) continue;
            String rest = path.substring(prefix.length());
            int slash = rest.indexOf('/');
            if (slash < 0) {
                String modName = rest.substring(0, rest.length() - 3);
                if (seen.add(modName)) out.add(mod(modName, "Arquivo " + path));
            } else {
                String subFolder = rest.substring(0, slash);
                if (seen.add(subFolder)) out.add(mod(subFolder, "Pasta " + prefix + subFolder + "/"));
            }
        }
        return out;
    }

    private static List<Item> listProjectModulesFlat(Map<String, String> projectFiles) {
        List<Item> out = new ArrayList<>();
        for (String path : projectFiles.keySet()) {
            if (path.endsWith(".py")) {
                String mod = path.substring(0, path.length() - 3).replace('/', '.');
                out.add(mod(mod, "Arquivo " + path));
            }
        }
        return out;
    }

    private static List<Item> extractModuleTopLevelSymbols(String source, boolean forDotAccess) {
        List<Item> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        Matcher defM = TOP_DEF_PATTERN.matcher(source);
        while (defM.find()) {
            String name = defM.group(1);
            String params = defM.group(2).trim();
            if (seen.add(name)) {
                String insert = name + "()";
                int cursorPos = params.isEmpty() ? insert.length() : insert.length() - 1;
                out.add(new Item(name, insert, cursorPos, Kind.FUNCTION,
                        name + "(" + params + ")", "Funcao exportada"));
            }
        }

        Matcher clsM = TOP_CLASS_PATTERN.matcher(source);
        while (clsM.find()) {
            String name = clsM.group(1);
            if (seen.add(name)) {
                if (forDotAccess) {
                    String insert = name + "()";
                    out.add(new Item(name, insert, insert.length() - 1, Kind.FUNCTION, "class " + name, "Classe exportada"));
                } else {
                    out.add(new Item(name, name, name.length(), Kind.FUNCTION, "class " + name, "Classe exportada"));
                }
            }
        }

        Matcher asgM = TOP_ASSIGN_PATTERN.matcher(source);
        while (asgM.find()) {
            String name = asgM.group(1);
            if (seen.add(name)) {
                out.add(new Item(name, name, name.length(), Kind.VARIABLE, name, "Variavel do modulo"));
            }
        }
        return out;
    }

    private static String resolveImportAlias(String source, String name) {
        Matcher m = IMPORT_PATTERN.matcher(source);
        while (m.find()) {
            String fullMod = m.group(1);
            String alias = m.group(2);
            if (alias != null && alias.equals(name)) {
                return fullMod;
            }
            if (alias == null && fullMod.equals(name)) {
                return fullMod;
            }
        }
        return name;
    }

    private static List<Item> extractLocalSymbols(String source) {
        List<Item> out = new ArrayList<>();
        Matcher defM = ANY_DEF_PATTERN.matcher(source);
        while (defM.find()) {
            String name = defM.group(1);
            String params = defM.group(2).trim();
            String insert = name + "()";
            int cursorPos = params.isEmpty() ? insert.length() : insert.length() - 1;
            out.add(new Item(name, insert, cursorPos, Kind.FUNCTION, name + "(" + params + ")", "Funcao definida no arquivo"));
        }
        Matcher clsM = ANY_CLASS_PATTERN.matcher(source);
        while (clsM.find()) {
            String name = clsM.group(1);
            String insert = name + "()";
            out.add(new Item(name, insert, insert.length() - 1, Kind.FUNCTION, "class " + name, "Classe definida no arquivo"));
        }
        Matcher asgM = ANY_ASSIGN_PATTERN.matcher(source);
        while (asgM.find()) {
            String name = asgM.group(1);
            out.add(new Item(name, name, Kind.VARIABLE, name, "Variavel local"));
        }
        return out;
    }

    private static List<Item> filterAndSort(List<Item> items, String prefix) {
        String low = prefix.toLowerCase(Locale.ROOT);
        List<Item> matched = new ArrayList<>();
        for (Item item : items) {
            String l = item.label().toLowerCase(Locale.ROOT);
            if (low.isEmpty() || l.startsWith(low) || l.contains(low)) {
                matched.add(item);
            }
        }
        matched.sort(Comparator
                .comparing((Item it) -> !it.label().toLowerCase(Locale.ROOT).startsWith(low))
                .thenComparing(it -> it.kind().ordinal())
                .thenComparing(Item::label));
        return matched;
    }

    private static boolean isIdentChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static Item kw(String label, String insert, String desc) {
        return new Item(label, insert, insert.length(), Kind.KEYWORD, label, desc);
    }

    private static Item kw(String label, String insert, int cursorOffset, String desc) {
        return new Item(label, insert, cursorOffset, Kind.KEYWORD, label, desc);
    }

    private static Item bi(String label, String insert, String sig, String desc) {
        if (insert.endsWith("(")) {
            String full = insert + ")";
            return new Item(label, full, full.length() - 1, Kind.BUILTIN, sig, desc);
        }
        return new Item(label, insert, insert.length(), Kind.BUILTIN, sig, desc);
    }

    private static Item mod(String name, String desc) {
        return new Item(name, name, Kind.MODULE, "module " + name, desc);
    }

    private static Item fn(String name, String insert, String sig, String desc) {
        if (insert.endsWith("(")) {
            String full = insert + ")";
            return new Item(name, full, full.length() - 1, Kind.METHOD, sig, desc);
        }
        return new Item(name, insert, insert.length(), Kind.METHOD, sig, desc);
    }

    private static Item prop(String name, String sig, String desc) {
        return new Item(name, name, Kind.PROPERTY, sig, desc);
    }
}
