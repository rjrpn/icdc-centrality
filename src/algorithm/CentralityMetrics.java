package algorithm;

import model.Graph;

import java.util.*;

/**
 * Implementa as métricas de centralidade individuais do artigo ICDC.
 *
 * Fórmulas (conforme Seção III do artigo):
 *
 *  DC(v)  = deg(v) / (n - 1)                              eq. (1)
 *
 *  CLC(v) = 2 * e(v) / (k(v) * (k(v) - 1))               eq. (4)
 *           onde e(v) = nº de arestas ENTRE vizinhos de v
 *
 *  ISC(v) = |N(v) ∩ Dδ| * d(v)                           eq. (5)
 *           onde Dδ = conjunto de nós com grau mínimo do grafo
 *
 * Estas são os blocos que a dupla vai combinar em ICDC.java (eq. 7).
 */
public class CentralityMetrics {

    private final Graph graph;

    // Cache de distâncias BFS para evitar recomputar O(n+m) várias vezes
    // chave = nó fonte → mapa de distâncias para todos os outros
    private final Map<Integer, Map<Integer, Integer>> distanceCache;

    public CentralityMetrics(Graph graph) {
        this.graph = graph;
        this.distanceCache = new HashMap<>();
    }

    // =========================================================================
    // 1. Degree Centrality — DC(v) = deg(v) / (n-1)          [eq. 1]
    // =========================================================================

    public double degreeCentrality(int v) {
        int n = graph.getNodeCount();
        if (n <= 1) return 0.0;
        return (double) graph.getDegree(v) / (n - 1);
    }

    /** Calcula DC para todos os nós. Retorna mapa nó → valor (ordem crescente de id) */
    public Map<Integer, Double> allDegreeCentrality() {
        Map<Integer, Double> result = new LinkedHashMap<>();
        List<Integer> sorted = new ArrayList<>(graph.getNodes());
        Collections.sort(sorted);
        for (int v : sorted) {
            result.put(v, degreeCentrality(v));
        }
        return result;
    }

    // =========================================================================
    // 2. Clustering Coefficient Centrality — CLC(v)            [eq. 4]
    //
    //    CLC(v) = 2 * e(v) / (k(v) * (k(v) - 1))
    //    onde e(v) = número de arestas entre os vizinhos de v
    //    Retorna 0 se k(v) < 2 (não há par de vizinhos possível)
    // =========================================================================

    public double clusteringCoefficient(int v) {
        List<Integer> neighbors = graph.getNeighbors(v);
        int k = neighbors.size();
        if (k < 2) return 0.0;

        int edgesBetweenNeighbors = 0;
        for (int i = 0; i < k; i++) {
            for (int j = i + 1; j < k; j++) {
                if (graph.areNeighbors(neighbors.get(i), neighbors.get(j))) {
                    edgesBetweenNeighbors++;
                }
            }
        }
        // Fator 2 no numerador evita dupla contagem — conforme eq. (4)
        return (2.0 * edgesBetweenNeighbors) / ((double) k * (k - 1));
    }

    /** Calcula CLC para todos os nós. Retorna mapa nó → valor (ordem crescente de id) */
    public Map<Integer, Double> allClusteringCoefficients() {
        Map<Integer, Double> result = new LinkedHashMap<>();
        List<Integer> sorted = new ArrayList<>(graph.getNodes());
        Collections.sort(sorted);
        for (int v : sorted) {
            result.put(v, clusteringCoefficient(v));
        }
        return result;
    }

    // =========================================================================
    // 3. Isolating Centrality — ISC(v)                         [eq. 5]
    //
    //    ISC(v) = |N(v) ∩ Dδ| * d(v)
    //    Dδ = conjunto de nós com grau MÍNIMO no grafo inteiro
    //    |N(v) ∩ Dδ| = quantos VIZINHOS de v têm grau mínimo
    // =========================================================================

    public double isolatingCentrality(int v) {
        int minDeg = graph.getMinDegree();
        List<Integer> neighbors = graph.getNeighbors(v);

        // Conta quantos vizinhos têm o grau mínimo
        long neighborsWithMinDeg = neighbors.stream()
                .filter(u -> graph.getDegree(u) == minDeg)
                .count();

        return (double) (neighborsWithMinDeg * graph.getDegree(v));
    }

    /** Calcula ISC para todos os nós. Retorna mapa nó → valor (ordem crescente de id) */
    public Map<Integer, Double> allIsolatingCentrality() {
        Map<Integer, Double> result = new LinkedHashMap<>();
        List<Integer> sorted = new ArrayList<>(graph.getNodes());
        Collections.sort(sorted);
        for (int v : sorted) {
            result.put(v, isolatingCentrality(v));
        }
        return result;
    }

    // =========================================================================
    // Distâncias com cache — usado por ICDC e pelas duplas
    // =========================================================================

    /**
     * Retorna o mapa de distâncias BFS a partir de 'source'.
     * Usa cache interno para não recalcular o mesmo BFS duas vezes.
     */
    public Map<Integer, Integer> getDistancesFrom(int source) {
        return distanceCache.computeIfAbsent(source, graph::bfsDistances);
    }

    /**
     * Distância entre dois nós (com cache).
     * Retorna Integer.MAX_VALUE se inalcançável.
     */
    public int getDistance(int source, int target) {
        if (source == target) return 0;
        return getDistancesFrom(source).getOrDefault(target, Integer.MAX_VALUE);
    }

    /** Pré-computa BFS para todos os nós (útil antes de calcular ICDC em massa) */
    public void precomputeAllDistances() {
        System.out.print("[CentralityMetrics] Pré-computando BFS para " + graph.getNodeCount() + " nós...");
        for (int v : graph.getNodes()) {
            getDistancesFrom(v);
        }
        System.out.println(" pronto.");
    }

    // =========================================================================
    // Utilitário: ranking top-N
    // =========================================================================

    /**
     * Retorna os top-N nós ordenados por valor decrescente de centralidade.
     * @param scores mapa nó → valor
     * @param topN   quantos nós retornar
     */
    public static List<Map.Entry<Integer, Double>> topN(Map<Integer, Double> scores, int topN) {
        List<Map.Entry<Integer, Double>> list = new ArrayList<>(scores.entrySet());
        list.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        return list.subList(0, Math.min(topN, list.size()));
    }

    // =========================================================================
    // Getters para a dupla usar em ICDC.java
    // =========================================================================

    public Graph getGraph() {
        return graph;
    }
}
