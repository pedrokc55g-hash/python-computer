package com.pythoncomputer.guide;

import java.util.ArrayList;
import java.util.List;

/**
 * Text of the in-game manual. Pure Java (no Minecraft classes) so it can be unit tested.
 *
 * Markup, one element per line:
 *   "# "  big heading        "## " sub heading      "- " bullet
 *   "> "  Python code line (">" alone = empty code line)
 *   "| "  monospace grid / table line
 *   ""    blank line         anything else: wrapped paragraph
 */
public final class GuideContent {
    public record Chapter(String title, String body) {}

    private GuideContent() {}

    public static List<Chapter> chapters() {
        List<Chapter> list = new ArrayList<>();
        list.add(new Chapter("Introdução", INTRO));
        list.add(new Chapter("Blocos e receitas", BLOCKS));
        list.add(new Chapter("Montando o PC", SETUP));
        list.add(new Chapter("A IDE", IDE));
        list.add(new Chapter("Linguagem", LANGUAGE));
        list.add(new Chapter("Funções embutidas", BUILTINS));
        list.add(new Chapter("Texto, listas, dict", METHODS));
        list.add(new Chapter("módulo computer", MOD_COMPUTER));
        list.add(new Chapter("módulo monitor", MOD_MONITOR));
        list.add(new Chapter("módulo disk", MOD_DISK));
        list.add(new Chapter("módulo redstone", MOD_REDSTONE));
        list.add(new Chapter("módulo wireless", MOD_WIRELESS));
        list.add(new Chapter("time, math, random", MOD_STD));
        list.add(new Chapter("Arquivos e import", FILES));
        list.add(new Chapter("Exemplos", EXAMPLES));
        list.add(new Chapter("Limites e erros", LIMITS));
        return list;
    }

    /** Every Python snippet in the manual (consecutive "> " lines form one snippet). */
    public static List<String> codeBlocks() {
        List<String> blocks = new ArrayList<>();
        for (Chapter c : chapters()) {
            StringBuilder cur = null;
            for (String line : c.body().split("\n", -1)) {
                if (line.startsWith(">")) {
                    if (cur == null) cur = new StringBuilder();
                    cur.append(line.length() > 2 ? line.substring(2) : "").append('\n');
                } else if (cur != null) {
                    blocks.add(cur.toString());
                    cur = null;
                }
            }
            if (cur != null) blocks.add(cur.toString());
        }
        return blocks;
    }

    private static final String INTRO = """
            # Python Computer
            Computadores programáveis em Python dentro do Minecraft, no estilo ComputerCraft, com uma IDE parecida com o VS Code.

            ## O que você precisa
            - Computador: executa os programas e já vem com slot de disco e Módulo de Internet integrados.
            - Disco de Memória: é onde TODOS os programas ficam salvos. Insira dentro do Computador (Shift + clique direito).
            - Energia (FE): Gerador de Energia Infinita (só criativo) ou qualquer fonte de FE de outro mod.
            - Monitor (opcional): uma tela extra no mundo.

            ## Primeiros passos
            - 1. Encoste o Gerador no Computador.
            - 2. Segure Shift e clique com o botão direito no Computador para abrir a Configuração.
            - 3. Coloque o Disco de Memória no slot do computador.
            - 4. Clique com o botão direito (sem Shift) no Computador: a IDE abre.
            - 5. No explorador, clique no ícone de novo arquivo e crie main.py.
            - 6. Escreva o código e aperte F5.

            > print("Olá, mundo!")

            Sem disco o computador não executa nada. Sem energia ele desliga e interrompe o programa.
            """;

    private static final String BLOCKS = """
            # Blocos e receitas
            Legenda: F = Barra de ferro, V = Painel de vidro, R = Pó de redstone, H = Funil.

            ## Computador
            Roda os programas Python. Clique direito abre a IDE. Guarda 20.000 FE.
            | F  F  F
            | F  V  F
            | F  R  F

            ## Monitor
            Tela de 32 x 14 caracteres com cores. Controlada pelo módulo monitor.
            | F  F  F
            | V  V  V
            | F  R  F

            ## Disco de Memória
            Item que guarda arquivos e pastas (até 128 arquivos de 64 KB). Coloque dentro do Computador usando Shift + clique direito. Sem forma:
            - Papel + Pó de redstone + Pepita de ferro + Lápis-lazúli

            ## Gerador de Energia Infinita
            Entrega 10.000 FE por tick para cada bloco vizinho que aceite energia. Não tem receita: só aparece no modo criativo, na aba Python Computer.

            ## Manual
            Este livro. Sem forma:
            - Livro + Pó de redstone

            ## Wireless Redstone Relay
            Recebe e emite redstone à distância. Clique direito mostra seu ID único (1, 2, 3...).
            | F  R  F
            | R  E  R
            | F  F  F
            (E = Pérola do End, R = Pó de redstone, F = Barra de ferro).

            ## Wireless Inventory Relay
            Lê o inventário de um baú/máquina encostada à distância. Clique direito mostra seu ID único.
            | F  B  F
            | R  E  R
            | F  F  F
            (B = Baú, E = Pérola do End, R = Pó de redstone, F = Barra de ferro).

            ## Wireless Entity Relay
            Detecta criaturas em um raio de 8 blocos ao redor. Clique direito mostra seu ID único.
            | F  P  F
            | R  E  R
            | F  F  F
            (P = Pólvora, E = Pérola do End, R = Pó de redstone, F = Barra de ferro).
            """;

    private static final String SETUP = """
            # Montando o PC
            ## Vizinhança
            O Monitor precisa estar ENCOSTADO no computador, em qualquer um dos 6 lados. Exemplo visto de cima:
            | [Monitor] [Computador]
            |           [Gerador]

            ## Configuração (Shift + Clique Direito)
            Segure Shift e clique com o botão direito no Computador para abrir a Configuração do PC:
            - Slot do Disco: insira ou retire o Disco de Memória.
            - Módulo de Internet: já vem integrado. Clique em Configurar para conectar relays wireless.

            ## Energia
            - O Computador aceita até 2.000 FE por tick e guarda 20.000 FE.
            - Parado ele gasta 5 FE por tick; rodando um programa gasta 20 FE por tick.
            - O Monitor guarda 5.000 FE e fica ligado enquanto o computador vizinho tiver energia.
            - O Gerador Infinito empurra energia para todos os vizinhos. Encoste-o no computador.
            - Qualquer cabo ou gerador de outros mods que entregue FE também funciona.

            ## Estados do computador
            - Apagado: sem energia.
            - Pronto: energia ok, nada rodando.
            - Executando: um programa está rodando.
            - Erro: o último programa falhou.
            A tela do bloco muda de cor conforme o estado.

            ## O disco
            - Se você tirar o disco com um programa rodando, ele é interrompido.
            - Se o computador ficar sem energia, o programa é interrompido.
            - Tudo que você salva na IDE é gravado no disco.
            """;

    private static final String IDE = """
            # A IDE
            Clique com o botão direito no Computador. A IDE copia o visual do VS Code.

            ## Áreas
            - Explorador (esquerda): árvore de pastas e arquivos do disco.
            - Abas: arquivos abertos. Um ponto branco indica alterações não salvas.
            - Painel inferior: TERMINAL mostra o que o programa imprime; PROBLEMAS lista os erros.
            - Barra de status: estado, disco, linha e coluna, energia e monitor.
            - Botões ▶ e ■ no topo executam e param o programa.

            ## Atalhos
            | F5          executa o arquivo atual
            | Ctrl+S      salva no disco
            | Ctrl+P      abre arquivo pelo nome
            | Ctrl+/      comenta e descomenta
            | Ctrl+D      duplica a linha
            | Ctrl+Z      desfaz
            | Ctrl+A/C/X/V seleciona, copia, recorta, cola
            | Ctrl+Espaço autocompletar
            | Ctrl+B      mostra e esconde o explorador
            | Ctrl+J      mostra e esconde o painel
            | F2          renomeia item selecionado
            | Delete      apaga item selecionado
            | Esc         fecha a IDE

            ## Editor
            - Enter mantém a indentação e aumenta após uma linha terminada em dois-pontos.
            - Tab insere 4 espaços.
            - Parênteses, colchetes, chaves e aspas fecham sozinhos.
            - O autocomplete abre ao digitar e depois de um ponto. Use setas, Tab ou Enter.

            Dica: ao rodar com F5 o arquivo é salvo antes.
            """;

    private static final String LANGUAGE = """
            # A linguagem
            Um Python simplificado, com blocos por indentação (4 espaços) e comentários com #.

            ## Variáveis e tipos
            Tipos: int (64 bits), float, str, bool, None, list, tuple, dict.
            > x = 10
            > pi = 3.14
            > nome = "Steve"
            > vivo = True
            > nada = None
            > lista = [1, 2, 3]
            > par = (1, 2)
            > mapa = {"a": 1, "b": 2}
            > a, b = 1, 2

            ## Operadores
            - Aritméticos: + - * / // % **
            - Atribuição composta: += -= *= /= //= %= **=
            - Comparação: == != < <= > >= (também encadeada)
            - Lógicos: and or not
            - Pertinência e identidade: in, not in, is, is not
            > ok = 1 < x < 20 and nome != "Alex"
            > texto = "ab" * 3
            > existe = 2 in lista

            ## Texto
            Aspas simples, duplas ou triplas. f-strings aceitam formato.
            > print(f"valor: {x}")
            > print(f"{3.14159:.2f}")
            > print(f"{255:x}")

            ## Condições e laços
            > if x > 5:
            >     print("grande")
            > elif x == 5:
            >     print("igual")
            > else:
            >     print("pequeno")
            >
            > for i in range(3):
            >     print(i)
            >
            > while x > 0:
            >     x -= 1
            >     if x == 3:
            >         break
            Também existem continue e pass.

            ## Fatias e índices
            > lista[0]
            > lista[-1]
            > lista[1:3]
            > lista[::-1]
            > nome[0:2]

            ## Funções
            Com valores padrão, argumentos nomeados e recursão.
            > def soma(a, b=1):
            >     return a + b
            >
            > print(soma(2))
            > print(soma(2, b=5))
            > dobro = lambda n: n * 2

            ## Listas por compreensão
            > pares = [n for n in range(10) if n % 2 == 0]

            ## Classes
            Classes simples com __init__ e métodos. Não há herança.
            > class Contador:
            >     def __init__(self, inicio=0):
            >         self.valor = inicio
            >
            >     def inc(self):
            >         self.valor += 1
            >         return self.valor
            >
            > c = Contador(10)
            > c.inc()

            ## Erros
            > try:
            >     y = 1 / 0
            > except Exception as erro:
            >     print(erro)
            > finally:
            >     print("fim")
            O except captura qualquer erro e a variável recebe a mensagem como texto. raise "mensagem" lança um erro.

            ## Variáveis globais
            Dentro de funções, use global para alterar uma variável de fora.
            > total = 0
            >
            > def somar(n):
            >     global total
            >     total += n

            ## Não suportado
            - with, yield, geradores, async
            - set, *args, **kwargs, decoradores
            - herança de classes e funções aninhadas que usam variáveis da função de fora
            - isinstance, input, str.format
            """;

    private static final String BUILTINS = """
            # Funções embutidas
            - print(*valores, sep=" ") - escreve no terminal da IDE
            - len(x) - tamanho de texto, lista, tupla, dict ou range
            - range(fim) / range(ini, fim) / range(ini, fim, passo)
            - str(x), int(x), float(x), bool(x) - conversões
            - int("ff", 16) - converte texto em outra base
            - type(x) - nome do tipo, como texto
            - abs(x), round(x), round(x, casas)
            - min(a, b, ...) / min(lista), max(...)
            - sum(lista), sum(lista, inicial)
            - list(x), tuple(x), dict(a=1, b=2)
            - sorted(x), sorted(x, reverse=True)
            - reversed(x) - devolve uma lista invertida
            - enumerate(x), enumerate(x, inicio) - pares (indice, valor)
            - zip(a, b, ...) - junta em tuplas
            - any(x), all(x)
            - chr(n), ord(c)
            - hex(n), bin(n)
            - open(caminho, modo) - veja o capítulo Arquivos

            ## Exemplo
            > for i, nome in enumerate(["a", "b", "c"]):
            >     print(i, nome)
            > print(sorted([3, 1, 2], reverse=True))
            > print(max(4, 9, 2))
            > print(sum(range(5)))
            """;

    private static final String METHODS = """
            # Texto, listas e dict
            ## Métodos de str
            - upper(), lower(), capitalize()
            - strip(), lstrip(), rstrip()
            - split(), split(sep)
            - join(lista) - usado no separador: ", ".join(lista)
            - replace(velho, novo)
            - startswith(x), endswith(x)
            - find(x), count(x)
            - isdigit(), isalpha()
            - zfill(n), ljust(n), rjust(n), center(n)

            ## Métodos de list
            - append(x), extend(outra), insert(i, x)
            - pop(), pop(i), remove(x), clear()
            - index(x), count(x)
            - sort(), sort(reverse=True), reverse()
            - copy()

            ## Métodos de dict
            - keys(), values(), items()
            - get(chave), get(chave, padrao)
            - pop(chave), update(outro), clear(), copy()

            ## Exemplo
            > frase = "  Python Computer  "
            > print(frase.strip().upper())
            > print(", ".join(["a", "b"]))
            > itens = {"ferro": 3}
            > itens["ouro"] = 1
            > for nome, qtd in itens.items():
            >     print(nome, qtd)
            """;

    private static final String MOD_COMPUTER = """
            # módulo computer
            > import computer

            - computer.get_energy() - FE armazenado agora
            - computer.get_max_energy() - capacidade máxima
            - computer.get_energy_percent() - porcentagem de 0 a 100
            - computer.get_pos() - tupla (x, y, z) do computador
            - computer.get_time() - hora do dia no mundo, de 0 a 24000
            - computer.has_monitor() - True se há monitor encostado
            - computer.has_disk() - True se há disco inserido

            ## Exemplo
            > import computer
            > x, y, z = computer.get_pos()
            > print(f"Estou em {x} {y} {z}")
            > print(f"Energia: {computer.get_energy_percent():.1f}%")
            """;

    private static final String MOD_MONITOR = """
            # módulo monitor
            Tela de 32 colunas por 14 linhas. A posição (0, 0) é o canto superior esquerdo.
            > import monitor

            - monitor.is_connected() - True se há monitor encostado
            - monitor.get_size() - devolve (32, 14)
            - monitor.clear() - limpa a tela e volta o cursor para (0, 0)
            - monitor.write(texto) - escreve no cursor
            - monitor.writeln(texto) - escreve e pula linha
            - monitor.set_cursor(x, y) - move o cursor
            - monitor.set_color(cor) - cor do texto
            - monitor.set_bg(cor) - cor de fundo
            - monitor.fill_rect(x, y, largura, altura, cor) - retângulo

            ## Cores
            Aceita nome, texto "#RRGGBB" ou número 0xRRGGBB.
            | black white red green lime blue navy cyan
            | yellow orange purple magenta pink gray dark_gray
            Também aceita em português: preto, branco, vermelho, verde, azul, ciano, amarelo, laranja, roxo, rosa, cinza.

            O texto quebra de linha sozinho e rola quando passa da última linha. Sem energia o monitor mostra SEM ENERGIA.

            ## Exemplo
            > import monitor
            > monitor.clear()
            > monitor.fill_rect(0, 0, 32, 1, "blue")
            > monitor.set_bg("blue")
            > monitor.set_color("yellow")
            > monitor.write("MEU PAINEL")
            > monitor.set_bg("black")
            > monitor.set_cursor(0, 2)
            > monitor.set_color("#56D364")
            > monitor.writeln("Tudo certo!")
            """;

    private static final String MOD_DISK = """
            # módulo disk
            Acessa o disco do Drive encostado. Os caminhos são relativos à raiz do disco.
            > import disk

            - disk.is_present() - True se há disco
            - disk.get_label() / disk.set_label(nome) - nome do disco
            - disk.list() / disk.list(pasta) - lista nomes; pastas terminam com /
            - disk.read(caminho) - lê o arquivo como texto
            - disk.write(caminho, texto) - cria ou substitui o arquivo
            - disk.delete(caminho) - apaga arquivo ou pasta, devolve True ou False
            - disk.mkdir(caminho) - cria pasta
            - disk.exists(caminho) - True se existe

            Sem disco, as funções (menos is_present) geram erro.

            ## Exemplo
            > import disk
            > if disk.is_present():
            >     disk.write("logs/ontem.txt", "tudo ok")
            >     print(disk.list("logs"))
            >     print(disk.read("logs/ontem.txt"))
            """;

    private static final String MOD_REDSTONE = """
            # módulo redstone
            O computador emite e lê sinais de redstone (0 a 15) pelos 6 lados.
            > import redstone

            - redstone.set_output(lado, forca) - emite sinal de 0 a 15
            - redstone.get_output(lado) - sinal que está sendo emitido
            - redstone.get_input(lado) - sinal recebido naquele lado
            - redstone.clear() - desliga todas as saídas

            ## Lados
            Relativos à frente do computador (a face com a tela):
            | front   frente    | left   esquerda
            | back    tras      | right  direita
            | top     cima      | bottom baixo
            Também aceita pontos cardeais: north, south, east, west.

            As saídas são desligadas quando o programa para ou a energia acaba.

            ## Exemplo
            > import redstone
            > import time
            > for i in range(5):
            >     redstone.set_output("right", 15)
            >     time.sleep(0.5)
            >     redstone.set_output("right", 0)
            >     time.sleep(0.5)
            """;

    private static final String MOD_WIRELESS = """
            # módulo wireless
            Controla relays Wireless à distância através do Módulo de Internet integrado no computador.

            ## Configurando no mundo
            - 1. Coloque um Relay (Redstone ou Inventory) onde quiser e clique com o botão direito para ver o ID (1, 2, 3...).
            - 2. Segure Shift e clique com o botão direito no computador, depois clique em "Configurar" no Módulo de Internet.
            - 3. Clique em "+ Nova Conexao", informe o ID do relay e dê um nome (ex.: "porta").

            ## Classe redstone_relay
            > from wireless import redstone_relay
            > porta = redstone_relay("porta")

            O construtor recebe o nome configurado no Signal IO. Se o nome não existir, gera erro.

            ## Métodos
            - is_online() - True se o relay está carregado e conectado
            - get_signal() - True se há sinal de redstone chegando no relay
            - get_value_of_signal() - força de 0 a 15 chegando no relay
            - set_signal(value=15) - faz o relay emitir redstone (0 a 15, padrão 15)

            ## Exemplo
            > import wireless
            > import time
            >
            > farol = wireless.redstone_relay("porta")
            > if farol.is_online():
            >     farol.set_signal(15)
            >     time.sleep(1)
            >     farol.set_signal(0)

            ## Classe inventory_relay
            > from wireless import inventory_relay
            > bau = inventory_relay("bau_ferro")
            > if bau.is_online():
            >     print(bau.get_quantity("minecraft:iron_ingot"))
            >     for item in bau.get_items():
            >         print(item["name"], item["value"], item["enchanted"])

            Métodos de inventory_relay:
            - is_online() - True se o relay está carregado e conectado
            - get_items() - lista de dicts com name, id, value, durability, max_durability, enchanted, enchantments
            - get_quantity(id) - quantidade total pelo ID do Minecraft (ex.: "minecraft:iron_ingot" ou "iron_ingot")

            ## Classe entity_relay
            > from wireless import entity_relay
            > sensor = entity_relay("entrada", 12)
            > if sensor.is_online():
            >     print(sensor.get_entitie("minecraft:creeper"))
            >     for ent in sensor.get_entities():
            >         print(ent["id"], ent["value"])

            Construtor: entity_relay(name, scan_radius=8) — raio em blocos de 1 a 64 (padrão 8).

            Métodos de entity_relay:
            - is_online() - True se o relay está carregado e conectado
            - get_entities() - lista de dicts com name, id, value e count das criaturas no raio
            - get_entitie(id) - quantidade de criaturas com aquele ID (ex.: "minecraft:creeper" ou "creeper")
            """;

    private static final String MOD_STD = """
            # time, math, random
            ## time
            > import time
            - time.sleep(segundos) - pausa SEM travar o jogo (mínimo 1 tick = 0,05 s)
            - time.ticks() - ticks do mundo
            - time.clock() - tempo do mundo em segundos

            ## math
            > import math
            - math.pi, math.e, math.tau
            - sin, cos, tan, asin, acos, atan, atan2(y, x)
            - sqrt(x), pow(x, y), exp(x)
            - log(x), log(x, base), log10(x)
            - floor(x), ceil(x), fabs(x)
            - radians(graus), degrees(rad)
            - clamp(valor, minimo, maximo)

            ## random
            > import random
            - random.random() - float de 0 a 1
            - random.randint(a, b) - inteiro de a até b
            - random.uniform(a, b) - float entre a e b
            - random.choice(lista) - item aleatório
            - random.shuffle(lista) - embaralha no lugar
            - random.seed(n) - fixa a semente

            ## Exemplo
            > import math
            > import random
            > print(math.sqrt(16))
            > print(random.randint(1, 6))
            """;

    private static final String FILES = """
            # Arquivos e import
            Todos os arquivos ficam no disco. Os caminhos usam / e são relativos à raiz do disco.

            ## import de arquivos
            Um arquivo .py do disco vira módulo. Se existe lib/util.py:
            > import lib.util
            > from lib.util import dobro
            > from lib.util import *
            Os módulos do mod (computer, monitor, disk, redstone, time, math, random) não precisam de arquivo.

            ## open
            open devolve um objeto com read(), readlines(), write(texto) e close(). Não existe with.
            Modos: "r" (padrão), "w" escreve, "a" acrescenta.
            > f = open("notas.txt", "w")
            > f.write("primeira linha")
            > f.close()
            >
            > g = open("notas.txt")
            > print(g.read())
            > g.close()

            ## Organização sugerida
            | disco/
            |   main.py
            |   lib/
            |     util.py
            |   dados/
            |     config.txt
            """;

    private static final String EXAMPLES = """
            # Exemplos
            ## Relógio no monitor
            > import computer
            > import monitor
            > import time
            >
            > while True:
            >     monitor.clear()
            >     monitor.set_color("cyan")
            >     monitor.writeln("Hora do mundo")
            >     monitor.set_color("white")
            >     monitor.writeln(str(computer.get_time()))
            >     time.sleep(1)

            ## Barra de energia
            > import computer
            > import monitor
            > import time
            >
            > while True:
            >     pct = computer.get_energy_percent()
            >     largura = int(pct / 100 * 30)
            >     monitor.clear()
            >     monitor.fill_rect(1, 3, 30, 1, "dark_gray")
            >     monitor.fill_rect(1, 3, largura, 1, "lime")
            >     monitor.set_cursor(1, 5)
            >     monitor.write(f"{pct:.0f}%")
            >     time.sleep(0.5)

            ## Alarme com redstone
            > import redstone
            > import time
            >
            > while True:
            >     if redstone.get_input("left") > 0:
            >         redstone.set_output("right", 15)
            >     else:
            >         redstone.set_output("right", 0)
            >     time.sleep(0.1)

            ## Salvar contador no disco
            > import disk
            >
            > n = 0
            > if disk.exists("contador.txt"):
            >     n = int(disk.read("contador.txt"))
            > n += 1
            > disk.write("contador.txt", str(n))
            > print(f"Esta é a execução número {n}")
            """;

    private static final String LIMITS = """
            # Limites e erros
            ## Execução
            - O programa roda em fatias de 2.000 instruções por tick. Um while True sem sleep não trava o servidor, mas gasta energia à toa.
            - Use time.sleep() em laços longos.
            - Profundidade máxima de recursão: 64 chamadas.
            - Pilha da VM limitada a 4.096 valores.
            - Textos e listas repetidos com * são limitados a 10.000 itens.

            ## Disco
            - Até 128 arquivos por disco e 64 KB por arquivo.
            - Nomes aceitam letras, números, ponto, hífen, sublinhado e espaço. Outros caracteres viram sublinhado.
            - Não é possível sair da raiz do disco com ../

            ## Mensagens de erro comuns
            - SyntaxError: código mal escrito; a linha aparece no painel Problemas e fica destacada no editor.
            - NameError: usou uma variável que não existe.
            - TypeError: operação com tipos incompatíveis.
            - ZeroDivisionError: divisão por zero.
            - IndexError e KeyError: índice ou chave inexistente.
            - ImportError: módulo ou arquivo não encontrado no disco.
            - RuntimeError: por exemplo, usar monitor sem monitor encostado ou disk sem disco.

            ## Dicas
            - Não aparece nada no monitor? Confira se está encostado e com energia.
            - Programa não inicia? Confira disco inserido e energia no computador.
            - Perdeu o programa? Ele está no disco: coloque o disco em qualquer computador.
            """;
}
