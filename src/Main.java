import algorithm.CentralityMetrics;
import algorithm.ICDC;
import algorithm.SIRSimulation;
import io.GraphReader;
import io.HtmlExporter;
import model.Graph;

import java.nio.file.*;
import java.util.*;

/**
 * Ponto de entrada da aplicação ICDC (IEEE Access 2023, Chiranjeevi et al.).
 *
 * Pipeline:
 *   PARTE 1: DC, CLC, ISC e BFS no toy network (Fig.1) — validação básica.
 *   PARTE 2: ICDC eq.(7) e simulação SIR comparando seeds de cada métrica.
 *
 * Valores-alvo (artigo p.5, exemplo manual):
 *   ISC(2) = 12, ICDC(2) ≈ 0.741, d(2,11) = 5
 */
public class Main {

    public static void main(String[] args) throws Exception {

        printHeader("ICDC - IEEE Access 2023 (Chiranjeevi et al.)");

        // PASSO 1: Carregar o toy network da Fig.1
        Graph g = GraphReader.toyNetwork();
        System.out.println();

        CentralityMetrics metrics = new CentralityMetrics(g);

        // PASSO 2: DC, CLC, ISC para todos os nós (Parte 1)
        Map<Integer, Double> dc  = metrics.allDegreeCentrality();
        Map<Integer, Double> clc = metrics.allClusteringCoefficients();
        Map<Integer, Double> isc = metrics.allIsolatingCentrality();

        // PASSO 3: ICDC para todos os nós (Parte 2)
        ICDC icdc = new ICDC(g, metrics);
        Map<Integer, Double> icdcScores = icdc.computeAll();

        // PASSO 4: Tabela completa (replica Table 5 do artigo)
        System.out.println("\n--- Tabela de centralidades (toy network, 12 nós) ---");
        System.out.printf("%-8s %-9s %-9s %-7s %-9s%n", "Vértice", "DC", "CLC", "ISC", "ICDC");
        System.out.println("-".repeat(45));

        List<Integer> nodes = new ArrayList<>(g.getNodes());
        Collections.sort(nodes);
        for (int v : nodes) {
            System.out.printf("%-8d %-9.4f %-9.4f %-7.1f %-9.4f%n",
                    v, dc.get(v), clc.get(v), isc.get(v), icdcScores.get(v));
        }

        // PASSO 5: Top-3 por cada métrica
        System.out.println("\n--- Top-3 nós influentes ---");
        System.out.println("DC   → " + formatTop(CentralityMetrics.topN(dc, 3)));
        System.out.println("CLC  → " + formatTop(CentralityMetrics.topN(clc, 3)));
        System.out.println("ISC  → " + formatTop(CentralityMetrics.topN(isc, 3)));
        System.out.println("ICDC → " + formatTop(CentralityMetrics.topN(icdcScores, 3)));

        // PASSO 6: Validação manual do vértice 2 (artigo p.5)
        System.out.println("\n--- Validação: vértice 2 (artigo p.5) ---");
        check("DC(2)",   dc.get(2),         0.3636, 1e-3);
        check("CLC(2)",  clc.get(2),        0.0,    1e-9);
        check("ISC(2)",  isc.get(2),        12.0,   1e-9);
        check("ICDC(2)", icdcScores.get(2), 0.741,  1e-3);

        System.out.println("\n--- Distâncias a partir do vértice 2 (artigo p.5) ---");
        int[] expected = {0, 1, 1, 1, 1, 2, 3, 3, 4, 4, 5, 5};
        int[] targets  = {2, 1, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};
        boolean allOk = true;
        for (int i = 0; i < targets.length; i++) {
            int dist = metrics.getDistance(2, targets[i]);
            boolean ok = (dist == expected[i]);
            if (!ok) allOk = false;
            System.out.printf("  d(2,%2d) = %d  [esperado %d] %s%n",
                    targets[i], dist, expected[i], ok ? "✓" : "✗");
        }
        System.out.println(allOk ? "\n✓ Todos os caminhos corretos!" : "\n✗ Verifique a BFS.");

        // PASSO 7: Simulação SIR comparando seeds de DC vs ISC vs ICDC
        printHeader("Simulação SIR (β = γ = 0.15, 40 passos × 100 iter.)");
        runSpreadingComparison(g, dc, isc, icdcScores, /*topK*/ 3,
                               /*beta*/ 0.15, /*gamma*/ 0.15);

        // PASSO 8: Traces SIR para tour comparativo (ICDC vs CLC)
        // ICDC, DC e ISC compartilham os mesmos top-3 = {2, 6, 10}, então só
        // pré-computamos 2 traces distintos: ICDC (articuladores) e CLC (cluster denso).
        List<Integer> nodeOrder = new ArrayList<>(g.getNodes());
        Collections.sort(nodeOrder);

        Map<String, HtmlExporter.SirAnimation> sirAnims = new LinkedHashMap<>();

        // Para cada estratégia: 1 trace single-run (animação) + reach médio sobre 100 iter (narrativa).
        // O average é o F(40) das Figs.3-5 do artigo — diferencia ICDC de CLC mesmo quando o single run empata.
        List<Integer> icdcSeeds = topNodes(icdcScores, 3);
        List<String> icdcFrames = encodeSirFrames(
                new SIRSimulation(g, 0.15, 0.15, 40, 1, 42L).runOnceWithTrace(icdcSeeds, 42L),
                nodeOrder);
        // Instâncias separadas com mesmo seed — as duas estratégias enfrentam
        // os mesmos 100 cenários aleatórios (comparação controlada)
        double icdcAvg = new SIRSimulation(g, 0.15, 0.15, 40, 100, 42L).finalReach(icdcSeeds);
        sirAnims.put("icdc", new HtmlExporter.SirAnimation(
                icdcFrames, nodeOrder, icdcSeeds, 0.15, 0.15, icdcAvg));

        List<Integer> clcSeeds = topNodes(clc, 3);
        List<String> clcFrames = encodeSirFrames(
                new SIRSimulation(g, 0.15, 0.15, 40, 1, 42L).runOnceWithTrace(clcSeeds, 42L),
                nodeOrder);
        double clcAvg = new SIRSimulation(g, 0.15, 0.15, 40, 100, 42L).finalReach(clcSeeds);
        sirAnims.put("clc", new HtmlExporter.SirAnimation(
                clcFrames, nodeOrder, clcSeeds, 0.15, 0.15, clcAvg));

        System.out.printf("Reach médio (100 iter): ICDC=%.2f, CLC=%.2f, diferença=%.2f%n",
                icdcAvg, clcAvg, icdcAvg - clcAvg);

        // PASSO 9: Exporta visualização HTML (Cytoscape.js standalone, com SIR)
        printHeader("Exportando visualização HTML");
        Path htmlOut = Paths.get("visualizacao.html");
        Path generated = HtmlExporter.export(
                g, dc, clc, isc, icdcScores,
                toyNetworkPositions(),
                "ICDC — Toy Network (Fig.1, 12 nós)",
                sirAnims, "icdc",
                htmlOut);
        System.out.println("HTML gerado em: " + generated);
        System.out.println("Abrir no navegador para visualizar (offline, sem servidor).");
        System.out.printf("Animações SIR embutidas: ICDC seeds=%s, CLC seeds=%s (%d frames cada)%n",
                icdcSeeds, clcSeeds, icdcFrames.size());

        printHeader("Pipeline completo. Parte 1 + Parte 2 OK.");
    }

    /**
     * Codifica o trace SIR como lista de strings: 1 char por nó (na ordem
     * de sortedNodes), por timestep. 'S'/'I'/'R'.
     */
    private static List<String> encodeSirFrames(
            List<Map<Integer, SIRSimulation.State>> trace,
            List<Integer> sortedNodes) {
        List<String> result = new ArrayList<>(trace.size());
        for (Map<Integer, SIRSimulation.State> snapshot : trace) {
            StringBuilder sb = new StringBuilder(sortedNodes.size());
            for (int v : sortedNodes) {
                SIRSimulation.State s = snapshot.get(v);
                sb.append(s == SIRSimulation.State.INFECTED ? 'I'
                        : s == SIRSimulation.State.RECOVERED ? 'R' : 'S');
            }
            result.add(sb.toString());
        }
        return result;
    }

    /**
     * Posições hard-coded reproduzindo o layout da Figura 1 do artigo:
     *   - cadeia horizontal 1-2-5-6-8 à esquerda/centro
     *   - leaves (3, 4) acima/abaixo de 2; (7) acima de 6
     *   - "pipa" 8-9-10-11 à direita (dois triângulos compartilhando aresta 9-10)
     *   - leaf 12 abaixo de 10
     * Coordenadas em pixels; eixo Y cresce para baixo (default Cytoscape).
     */
    private static Map<Integer, int[]> toyNetworkPositions() {
        Map<Integer, int[]> p = new LinkedHashMap<>();
        p.put(1,  new int[]{ 60,  220});
        p.put(2,  new int[]{180,  220});
        p.put(3,  new int[]{180,   90});
        p.put(4,  new int[]{180,  350});
        p.put(5,  new int[]{300,  220});
        p.put(6,  new int[]{420,  220});
        p.put(7,  new int[]{420,   90});
        p.put(8,  new int[]{540,  220});
        p.put(9,  new int[]{660,  130});
        p.put(10, new int[]{660,  310});
        p.put(11, new int[]{780,  220});
        p.put(12, new int[]{660,  430});
        return p;
    }

    /**
     * Pega top-K nós de cada métrica como sementes, roda SIR para cada conjunto
     * e imprime F(t) = |I(t)| + |R(t)| média em pontos selecionados do tempo.
     * É essa a comparação central das Figuras 3-5 do artigo.
     */
    private static void runSpreadingComparison(
            Graph g,
            Map<Integer, Double> dc,
            Map<Integer, Double> isc,
            Map<Integer, Double> icdcScores,
            int k, double beta, double gamma) {

        Map<String, List<Integer>> seedSets = new LinkedHashMap<>();
        seedSets.put("DC",   topNodes(dc,         k));
        seedSets.put("ISC",  topNodes(isc,        k));
        seedSets.put("ICDC", topNodes(icdcScores, k));

        System.out.printf("Sementes (top-%d por métrica):%n", k);
        seedSets.forEach((name, list) ->
                System.out.printf("  %-5s → %s%n", name, list));
        System.out.println();

        int[] sampleSteps = {1, 5, 10, 20, 30, 40};

        System.out.printf("%-6s", "métrica");
        for (int t : sampleSteps) System.out.printf("  t=%-4d", t);
        System.out.println();
        System.out.println("-".repeat(8 + sampleSteps.length * 8));

        for (Map.Entry<String, List<Integer>> e : seedSets.entrySet()) {
            // Mesma seed para todas → comparação justa entre métricas
            SIRSimulation sir = new SIRSimulation(g, beta, gamma, 40, 100, 42L);
            double[] curve = sir.averageCumulativeInfected(e.getValue());
            System.out.printf("%-6s", e.getKey());
            for (int t : sampleSteps) {
                System.out.printf("  %-6.2f", curve[t]);
            }
            System.out.println();
        }
        System.out.println();
        System.out.println("F(t) = |I(t)| + |R(t)|. Quanto maior e mais cedo,");
        System.out.println("melhor a métrica para identificar nós espalhadores.");
    }

    // ---------- helpers ----------

    private static List<Integer> topNodes(Map<Integer, Double> scores, int k) {
        List<Integer> result = new ArrayList<>();
        for (Map.Entry<Integer, Double> e : CentralityMetrics.topN(scores, k)) {
            result.add(e.getKey());
        }
        return result;
    }

    private static String formatTop(List<Map.Entry<Integer, Double>> top) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Double> e : top) {
            sb.append(String.format("nó %d (%.4f)  ", e.getKey(), e.getValue()));
        }
        return sb.toString();
    }

    private static void check(String label, double actual, double expected, double tol) {
        boolean ok = Math.abs(actual - expected) <= tol;
        System.out.printf("%-9s = %-9.4f  (esperado %-7.4f) %s%n",
                label, actual, expected, ok ? "✓" : "✗");
    }

    private static void printHeader(String title) {
        System.out.println();
        System.out.println("=".repeat(60));
        System.out.println("  " + title);
        System.out.println("=".repeat(60));
    }
}
