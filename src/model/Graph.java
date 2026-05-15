package model;

import java.util.*;

/**
 * Grafo não-direcionado representado por lista de adjacência.
 *
 * Fornece:
 *  - addEdge / getNeighbors / getDegree
 *  - getMinDegree()          → usado em ISC (Dδ)
 *  - shortestPath(v, u)      → BFS, O(n+m)
 *  - allShortestPaths(v)     → BFS a partir de v para todos os nós, retorna map
 *
 * Notação do artigo: G = (V, E), n = |V|, m = |E|, k = grau máximo
 */
public class Graph {

    // Mapa: id do nó → lista de ids dos vizinhos
    private final Map<Integer, List<Integer>> adjacency;
    private int edgeCount;

    public Graph() {
        this.adjacency = new HashMap<>();
        this.edgeCount = 0;
    }

    // -------------------------------------------------------------------------
    // Construção do grafo
    // -------------------------------------------------------------------------

    /** Garante que o nó existe mesmo sem arestas */
    public void addNode(int id) {
        adjacency.putIfAbsent(id, new ArrayList<>());
    }

    /** Adiciona aresta não-direcionada (u, v) */
    public void addEdge(int u, int v) {
        addNode(u);
        addNode(v);
        // Evita arestas duplicadas e self-loops
        if (u == v) return;
        if (!adjacency.get(u).contains(v)) {
            adjacency.get(u).add(v);
            adjacency.get(v).add(u);
            edgeCount++;
        }
    }

    // -------------------------------------------------------------------------
    // Consultas básicas
    // -------------------------------------------------------------------------

    public Set<Integer> getNodes() {
        return Collections.unmodifiableSet(adjacency.keySet());
    }

    public List<Integer> getNeighbors(int v) {
        return adjacency.getOrDefault(v, Collections.emptyList());
    }

    /** d(v) — grau do nó v */
    public int getDegree(int v) {
        return adjacency.getOrDefault(v, Collections.emptyList()).size();
    }

    /** n — número total de nós */
    public int getNodeCount() {
        return adjacency.size();
    }

    /** m — número total de arestas */
    public int getEdgeCount() {
        return edgeCount;
    }

    /**
     * Dδ — grau mínimo do grafo.
     * Usado em ISC: |N(v) ∩ Dδ|  conta vizinhos com grau == grau_mínimo
     */
    public int getMinDegree() {
        return adjacency.keySet().stream()
                .mapToInt(this::getDegree)
                .min()
                .orElse(0);
    }

    /** Grau máximo k — usado na análise de complexidade */
    public int getMaxDegree() {
        return adjacency.keySet().stream()
                .mapToInt(this::getDegree)
                .max()
                .orElse(0);
    }

    // -------------------------------------------------------------------------
    // BFS — menor caminho
    // -------------------------------------------------------------------------

    /**
     * Calcula a distância do menor caminho entre v e u.
     * Retorna Integer.MAX_VALUE se não existe caminho.
     * Complexidade: O(n + m)
     */
    public int shortestPath(int source, int target) {
        if (source == target) return 0;
        Map<Integer, Integer> dist = bfsDistances(source);
        return dist.getOrDefault(target, Integer.MAX_VALUE);
    }

    /**
     * BFS a partir de 'source', retorna mapa id → distância para todos os nós.
     * Nós inalcançáveis não aparecem no mapa.
     * Complexidade: O(n + m)
     */
    public Map<Integer, Integer> bfsDistances(int source) {
        Map<Integer, Integer> dist = new HashMap<>();
        Queue<Integer> queue = new LinkedList<>();
        dist.put(source, 0);
        queue.add(source);

        while (!queue.isEmpty()) {
            int current = queue.poll();
            int currentDist = dist.get(current);
            for (int neighbor : getNeighbors(current)) {
                if (!dist.containsKey(neighbor)) {
                    dist.put(neighbor, currentDist + 1);
                    queue.add(neighbor);
                }
            }
        }
        return dist;
    }

    // -------------------------------------------------------------------------
    // Utilitários
    // -------------------------------------------------------------------------

    /** Verifica se dois nós são vizinhos diretos */
    public boolean areNeighbors(int u, int v) {
        return adjacency.getOrDefault(u, Collections.emptyList()).contains(v);
    }

    @Override
    public String toString() {
        return String.format("Graph[nodes=%d, edges=%d, maxDegree=%d, minDegree=%d]",
                getNodeCount(), getEdgeCount(), getMaxDegree(), getMinDegree());
    }
}
