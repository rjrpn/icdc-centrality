# ICDC — Implementação Java

> **Artigo:** _ICDC: Ranking Influential Nodes in Complex Networks Based on
> Isolating and Clustering Coefficient Centrality Measures_
> Chiranjeevi et al. — IEEE Access, vol. 11, 2023
> [IEEE Xplore](https://ieeexplore.ieee.org/document/10299618) · [DOI 10.1109/ACCESS.2023.3328345](https://doi.org/10.1109/ACCESS.2023.3328345)

> **Disciplina:** Resolução de Problemas com Grafos

**Demo ao vivo:**
[Visualização interativa](https://rjrpn.github.io/icdc-centrality/visualizacao.html) · [Slides da apresentação](https://rjrpn.github.io/icdc-centrality/slides/Apresentacao%20ICDC%20v2.html)

---

## Sobre o ICDC

Em redes complexas (grafos do mundo real — redes sociais, biológicas, de
computadores), uma pergunta central é: **quais são os nós mais influentes
para espalhar informação?** As métricas clássicas (Degree, Betweenness,
Closeness) olham só para um aspecto — conexões locais ou caminhos globais.

O artigo propõe a **ICDC** (_Isolating Clustering Distance Centrality_),
que combina três ingredientes em uma única pontuação (eq. 7 do artigo):

- **ISC** — quanto o nó isola partes da rede (papel de "ponte").
- **CLC** — quanto os vizinhos do nó formam grupos densos.
- **Distância** — quão próximo o nó está dos demais nós em média.

---

## Status

- [x] Estrutura de grafo com lista de adjacência e BFS
- [x] DC, CLC, ISC (centralidades base)
- [x] **ICDC** (eq. 7 do artigo)
- [x] **Simulação SIR** comparando seeds de cada métrica
- [x] Validação manual: `ICDC(2) = 0.7409` no toy network (artigo p.5: 0.741)
- [x] **Visualização HTML interativa** standalone com Cytoscape.js (`visualizacao.html`)
- [x] **Tour Guiado** com 14 beats comparando articuladores (ICDC) vs cluster denso (CLC)

---

## Pré-requisitos

- **JDK 17** ou superior (testado em JDK 21).
- Sem dependências externas — usa apenas `java.util` e `java.io`.

---

## Estrutura do projeto

```
src/
├── Main.java                         ponto de entrada
├── model/
│   └── Graph.java                    lista de adjacência + BFS
├── io/
│   ├── GraphReader.java              edge-list + toy network da Fig.1
│   └── HtmlExporter.java             gera visualizacao.html standalone
└── algorithm/
    ├── CentralityMetrics.java        DC, CLC, ISC, cache de BFS
    ├── ICDC.java                     fórmula eq.(7)
    └── SIRSimulation.java            modelo SIR (β, γ ∈ [0.01, 0.2]) + trace por timestep
```

---

## Como rodar

### Linha de comando

```bash
javac -d build -encoding UTF-8 src/Main.java src/model/*.java src/io/*.java src/algorithm/*.java
java -cp build -Dfile.encoding=UTF-8 Main
```

> **No terminal do Windows (cmd/PowerShell):** se acentos saírem como `?`,
> rode `chcp 65001` antes do `java` para mudar o code page para UTF-8.

### IntelliJ IDEA

1. Abra a pasta do projeto. O `ICDC_Project.iml` já marca `src/` como
   _sources root_.
2. **Run → Edit Configurations…** → **+ Add → Application** → Main class:
   `Main`.
3. Run.

---

## Saída esperada (toy network da Fig.1)

```
--- Tabela de centralidades (toy network, 12 nós) ---
Vértice  DC        CLC       ISC     ICDC
---------------------------------------------
1        0.0909    0.0000    0.0     0.0000
2        0.3636    0.0000    12.0    0.7409   ← validado vs artigo p.5
3        0.0909    0.0000    0.0     0.0000
4        0.0909    0.0000    0.0     0.0000
5        0.1818    0.0000    0.0     0.0000
6        0.2727    0.0000    3.0     0.4019
7        0.0909    0.0000    0.0     0.0000
8        0.2727    0.3333    0.0     0.0000
9        0.2727    0.6667    0.0     0.0000
10       0.3636    0.3333    4.0     0.7979
11       0.1818    1.0000    0.0     0.0000
12       0.0909    0.0000    0.0     0.0000
```

Em seguida o programa valida `DC(2)`, `CLC(2)`, `ISC(2)`, `ICDC(2)` e
todas as distâncias `d(2,u)` da página 5 do artigo (todas marcam ✓), e
roda a comparação SIR descrita mais abaixo.

---

## ⚠️ Discrepância Tabela 5 vs Figura 1 do artigo

A **Tabela 5** do artigo (p.5) tem typos nas colunas DC, ISC e ICDC para
alguns vértices. A topologia real está na **Figura 1**, e os valores de
CLC e ICDC do **exemplo manual** (também na p.5) batem com a figura, não
com a Tabela 5.

| Vértice | Tabela 5 (typo) | Figura 1 (correto) |
|---------|-----------------|--------------------|
| v7      | grau 2          | grau 1             |
| v8      | grau 4          | grau 3             |
| v10     | grau 3          | grau 4             |
| v11     | grau 1          | grau 2             |

A diferença é **uma única aresta**: na Figura 1 existe `10–11` (formando
o triângulo `9-10-11`) e **não** existe `7–8`. Com isso, todos os valores
do exemplo manual (`CLC(8)=1/3`, `CLC(9)=2/3`, `CLC(10)=1/3`, `CLC(11)=1`,
`ICDC(2)=0.741`) batem exatamente.

A topologia em `GraphReader.toyNetwork()` segue a Figura 1.

---

## Fórmulas implementadas

```
DC(v)   = deg(v) / (n - 1)                                   eq. (1)

CLC(v)  = 2 · e(v) / (k(v) · (k(v) - 1))                     eq. (4)
          e(v) = nº de arestas entre vizinhos de v
          k(v) = grau de v

ISC(v)  = |N(v) ∩ Dδ| × d(v)                                 eq. (5)
          Dδ   = nós com grau mínimo do grafo
          d(v) = grau de v

ICDC(v) = (ISC(v)/n) × Σ_{u≠v} [√CLC(u) / d(v,u)]            eq. (7)
```

Complexidade do ICDC para o grafo todo: **O(n · (k² + n + m))**
(Tabela 4 do artigo), onde `n` = nós, `m` = arestas, `k` = grau máximo.

---

## Usando datasets reais

Os datasets do artigo estão em https://networkrepository.com em formato
edge-list (`u v` por linha). Salve em `datasets/` na raiz do projeto:

| Dataset           | Nós    | Arestas |
|-------------------|--------|---------|
| ca-netscience     | 379    | 914     |
| soc-wiki-vote     | 889    | 2.914   |
| facebook-combined | 4.039  | 88.234  |
| Fb_Pages          | 14.113 | 52.310  |

Exemplo de uso end-to-end:

```java
Graph g = GraphReader.fromFile("datasets/ca-netscience.edges");

ICDC icdc = new ICDC(g);
Map<Integer, Double> scores = icdc.computeAll();

// Top-10 nós mais influentes
for (var e : CentralityMetrics.topN(scores, 10)) {
    System.out.printf("nó %d → ICDC = %.4f%n", e.getKey(), e.getValue());
}
```

---

## Simulação SIR

`Main` roda automaticamente uma comparação SIR usando os top-3 nós de
cada métrica como sementes. No toy network DC, ISC e ICDC escolhem o
mesmo conjunto `{2, 6, 10}` — o próprio artigo (p.5) reconhece:

> _"DC, ISC, and ICDC performance is the same because of the small
> network size."_

Em redes grandes, ICDC tende a se destacar (Figs. 3–5 do artigo).

**Parâmetros padrão** (Sec. V-B): β = γ = 0.15, 40 passos, 100 iterações.

Para variar:

```java
List<Integer> seeds = List.of(2, 10, 6);
SIRSimulation sir = new SIRSimulation(g, /*β*/ 0.05, /*γ*/ 0.05,
                                      /*passos*/ 40, /*iterações*/ 100,
                                      /*seed RNG*/ 42L);
double[] curve = sir.averageCumulativeInfected(seeds);
// curve[t] = média de |I(t) ∪ R(t)| em 100 simulações
```

---

## Visualização HTML interativa

Após rodar `Main`, é gerado um arquivo `visualizacao.html` na raiz do
projeto. **Standalone** (Cytoscape.js via CDN, dados embutidos como JSON
literal) — basta abrir no navegador, sem servidor.

### Recursos

- **Layout fiel à Fig.1** do artigo (posições hard-coded dos 12 nós)
- **4 botões de métrica** (DC / CLC / ISC / ICDC) — alternam ao vivo:
  tamanho do nó proporcional à métrica selecionada, top-3 destacado em
  **azul** (`#2563eb`)
- **Hover nos nós** mostra todos os valores (DC, CLC, ISC, ICDC, grau)
- **Painel lateral** com top-3 da métrica atual + legenda + stats
- **Animação SIR** com Play / Pause / Reset / slider de step (350 ms/frame).
  Cores: cinza = Susceptível, **vermelho** = Infectado, **verde** = Recuperado
- **Trace SIR pré-computado** para 2 estratégias de seed:
  - ICDC top-3 = `{10, 2, 6}` (articuladores)
  - CLC  top-3 = `{11, 9, 8}` (cluster denso)
- **Tour Guiado** com 14 beats — narrativa pedagógica comparando as
  duas estratégias, com Anterior/Próximo/Pular, atalhos de teclado
  (`←`, `→`, `Enter`, `Esc`) e bloqueio de UI via `inert` durante o tour
- **Conclusão dinâmica** mostrando alcance médio sobre 100 iterações
  (ICDC=8.37 vs CLC=6.00) — reproduz visualmente o experimento das
  Figs. 3-5 do artigo

### Encoding

A página usa UTF-8 e funciona offline depois do primeiro load (Cytoscape.js
fica em cache do browser). Testada em Chrome e Edge.

---

## Documentação adicional

- **`slides/Apresentacao ICDC v2.html`** — slides da apresentação (arquivo
  standalone, abre direto no navegador; requer `slides/deck-stage.js` no
  mesmo diretório). Contém 15 slides cobrindo motivação, fórmulas, toy
  network, hipóteses ICDC vs CLC, modelo SIR e resultados
  (ICDC=8.37 vs CLC=5.76).

---

## GitHub — o que commitar

Para um repositório público, o `.gitignore` recomendado exclui apenas
artefatos de build e configurações locais de IDE:

```
# Build
build/
out/

# IntelliJ
.idea/workspace.xml
.idea/tasks.xml
*.iws

# Datasets grandes (baixar de networkrepository.com)
datasets/

# Artigo (copyright IEEE)
*.pdf
```

Arquivos que **devem** entrar no repositório:
`src/`, `README.md`, `visualizacao.html`,
`ICDC_Project.iml`, `.idea/.gitignore`, `.idea/misc.xml`,
`.idea/modules.xml`.
