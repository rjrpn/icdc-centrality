package algorithm;

import model.Graph;

import java.util.*;

/**
 * ICDC — Isolating Clustering Distance Centrality
 *
 * Fórmula principal (eq. 7 do artigo):
 *
 *   ICDC(v) = (ISC(v) / n)  ×  Σ(u≠v) [ √CLC(u) / d(v,u) ]
 *
 * Onde:
 *   - ISC(v)  → isolating centrality de v       [CentralityMetrics.isolatingCentrality]
 *   - n       → número total de nós             [graph.getNodeCount()]
 *   - CLC(u)  → clustering coefficient de u     [CentralityMetrics.clusteringCoefficient]
 *   - d(v,u)  → menor caminho entre v e u       [metrics.getDistance]
 *
 * Termos com d(v,u) = 0 (auto-laço ou nó inalcançável) são pulados.
 * Termos com CLC(u) = 0 contribuem 0 e também são pulados (otimização).
 *
 * Complexidade: O(n(k² + n + m)) conforme Tabela 4 do artigo.
 */
public class ICDC {

    private final Graph graph;
    private final CentralityMetrics metrics;

    public ICDC(Graph graph) {
        this.graph = graph;
        this.metrics = new CentralityMetrics(graph);
    }

    /** Permite reaproveitar uma instância de CentralityMetrics e seu cache de BFS. */
    public ICDC(Graph graph, CentralityMetrics metrics) {
        this.graph = graph;
        this.metrics = metrics;
    }

    // =========================================================================
    // 1. ICDC para um único nó v — eq. (7)
    // =========================================================================
    public double compute(int v) {
        int n = graph.getNodeCount();
        if (n <= 1) return 0.0;

        double iscV = metrics.isolatingCentrality(v);
        // Curto-circuito: se ISC(v) = 0, o produto inteiro é 0
        if (iscV == 0.0) return 0.0;

        double sum = 0.0;
        for (int u : graph.getNodes()) {
            if (u == v) continue;
            int dist = metrics.getDistance(v, u);
            if (dist <= 0 || dist == Integer.MAX_VALUE) continue;
            double clcU = metrics.clusteringCoefficient(u);
            if (clcU <= 0.0) continue;
            sum += Math.sqrt(clcU) / dist;
        }
        return (iscV / n) * sum;
    }

    // =========================================================================
    // 2. ICDC para todos os nós
    // =========================================================================
    public Map<Integer, Double> computeAll() {
        // Pré-computar BFS evita recalcular distâncias em grafos grandes
        metrics.precomputeAllDistances();

        Map<Integer, Double> result = new LinkedHashMap<>();
        List<Integer> nodes = new ArrayList<>(graph.getNodes());
        Collections.sort(nodes);
        for (int v : nodes) {
            result.put(v, compute(v));
        }
        return result;
    }

    // =========================================================================
    // 3. Top-N nós mais influentes
    // =========================================================================
    public List<Map.Entry<Integer, Double>> topInfluential(int n) {
        Map<Integer, Double> scores = computeAll();
        return CentralityMetrics.topN(scores, n);
    }

    public CentralityMetrics getMetrics() {
        return metrics;
    }
}
