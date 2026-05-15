package algorithm;

import model.Graph;

import java.util.*;

/**
 * Simulação SIR (Susceptible → Infected → Recovered)
 *
 * Conforme Seção V-B do artigo:
 *   - β = taxa de infecção (0.01 a 0.2)
 *   - γ = taxa de recuperação
 *   - 100 iterações, 40 passos de tempo
 *   - Nós semente = top-N do ICDC (ou outra métrica)
 *
 * Métrica retornada: F(t) = |I(t)| + |R(t)| (alcance acumulado).
 * É essa a curva que o artigo plota nas Figuras 3-5 para comparar
 * a eficácia das métricas de centralidade.
 */
public class SIRSimulation {

    public enum State { SUSCEPTIBLE, INFECTED, RECOVERED }

    private final Graph graph;
    private final double beta;    // taxa de infecção
    private final double gamma;   // taxa de recuperação
    private final int timeSteps;
    private final int iterations;
    private final Random random;

    public SIRSimulation(Graph graph, double beta, double gamma) {
        this(graph, beta, gamma, 40, 100, 42L);
    }

    public SIRSimulation(Graph graph, double beta, double gamma,
                         int timeSteps, int iterations, long seed) {
        this.graph = graph;
        this.beta = beta;
        this.gamma = gamma;
        this.timeSteps = timeSteps;
        this.iterations = iterations;
        this.random = new Random(seed);
    }

    // =========================================================================
    // 1. Uma iteração da simulação SIR
    // =========================================================================
    /**
     * Executa UMA simulação SIR.
     *
     * @param seedNodes nós inicialmente infectados
     * @return array de tamanho timeSteps+1 com F(t) = |I(t)| + |R(t)| em cada passo
     */
    public int[] runOnce(List<Integer> seedNodes) {
        Map<Integer, State> state = new HashMap<>();
        for (int v : graph.getNodes()) {
            state.put(v, State.SUSCEPTIBLE);
        }
        for (int s : seedNodes) {
            if (state.containsKey(s)) {
                state.put(s, State.INFECTED);
            }
        }

        int[] cumulative = new int[timeSteps + 1];
        cumulative[0] = countInfectedPlusRecovered(state);

        for (int t = 1; t <= timeSteps; t++) {
            // Snapshot dos nós infectados no início do passo —
            // mudanças acontecem todas em paralelo, com base no estado anterior.
            // Ordem determinística (sort) garante mesma sequência de chamadas ao RNG
            // independente da ordem interna do HashMap — necessário para reprodutibilidade.
            List<Integer> currentlyInfected = new ArrayList<>();
            for (Map.Entry<Integer, State> e : state.entrySet()) {
                if (e.getValue() == State.INFECTED) currentlyInfected.add(e.getKey());
            }
            Collections.sort(currentlyInfected);

            Map<Integer, State> next = new HashMap<>(state);

            for (int v : currentlyInfected) {
                // Tentativa de infectar cada vizinho susceptível
                for (int u : graph.getNeighbors(v)) {
                    if (state.get(u) == State.SUSCEPTIBLE
                            && next.get(u) == State.SUSCEPTIBLE
                            && random.nextDouble() < beta) {
                        next.put(u, State.INFECTED);
                    }
                }
                // Recuperação do próprio nó
                if (random.nextDouble() < gamma) {
                    next.put(v, State.RECOVERED);
                }
            }

            state = next;
            cumulative[t] = countInfectedPlusRecovered(state);
        }
        return cumulative;
    }

    // =========================================================================
    // 2. Média de 'iterations' simulações
    // =========================================================================
    public double[] averageCumulativeInfected(List<Integer> seedNodes) {
        double[] avg = new double[timeSteps + 1];
        for (int it = 0; it < iterations; it++) {
            int[] run = runOnce(seedNodes);
            for (int t = 0; t < avg.length; t++) {
                avg[t] += run[t];
            }
        }
        for (int t = 0; t < avg.length; t++) {
            avg[t] /= iterations;
        }
        return avg;
    }

    /** F(timeSteps) — valor final de alcance médio. Útil para comparar métricas. */
    public double finalReach(List<Integer> seedNodes) {
        double[] curve = averageCumulativeInfected(seedNodes);
        return curve[curve.length - 1];
    }

    // =========================================================================
    // 3. Trace completo de uma simulação — usado para animar a propagação no HTML
    // =========================================================================
    /**
     * Executa UMA simulação SIR e retorna o estado de TODOS os nós em CADA passo.
     * Usa um Random local seedado pelo parâmetro — chamadas com o mesmo seed
     * produzem o mesmo trace, independente do estado interno do this.random.
     *
     * @return lista de tamanho timeSteps+1, onde cada elemento é o snapshot
     *         {nó → estado} naquele instante.
     */
    public List<Map<Integer, State>> runOnceWithTrace(List<Integer> seedNodes, long seed) {
        Random rng = new Random(seed);

        Map<Integer, State> state = new HashMap<>();
        for (int v : graph.getNodes()) state.put(v, State.SUSCEPTIBLE);
        for (int s : seedNodes) {
            if (state.containsKey(s)) state.put(s, State.INFECTED);
        }

        List<Map<Integer, State>> trace = new ArrayList<>(timeSteps + 1);
        trace.add(new HashMap<>(state));

        for (int t = 1; t <= timeSteps; t++) {
            List<Integer> currentlyInfected = new ArrayList<>();
            for (Map.Entry<Integer, State> e : state.entrySet()) {
                if (e.getValue() == State.INFECTED) currentlyInfected.add(e.getKey());
            }
            Collections.sort(currentlyInfected);

            Map<Integer, State> next = new HashMap<>(state);
            for (int v : currentlyInfected) {
                for (int u : graph.getNeighbors(v)) {
                    if (state.get(u) == State.SUSCEPTIBLE
                            && next.get(u) == State.SUSCEPTIBLE
                            && rng.nextDouble() < beta) {
                        next.put(u, State.INFECTED);
                    }
                }
                if (rng.nextDouble() < gamma) {
                    next.put(v, State.RECOVERED);
                }
            }
            state = next;
            trace.add(new HashMap<>(state));
        }
        return trace;
    }

    // -------------------------------------------------------------------------
    private int countInfectedPlusRecovered(Map<Integer, State> state) {
        int count = 0;
        for (State s : state.values()) {
            if (s == State.INFECTED || s == State.RECOVERED) count++;
        }
        return count;
    }

    public int getTimeSteps() { return timeSteps; }
    public int getIterations() { return iterations; }
    public double getBeta() { return beta; }
    public double getGamma() { return gamma; }
}
