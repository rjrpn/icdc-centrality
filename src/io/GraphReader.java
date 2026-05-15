package io;

import model.Graph;

import java.io.*;
import java.nio.file.*;

/**
 * Lê grafos no formato de lista de arestas (edge-list).
 *
 * Formatos suportados:
 *  - Linhas "u v"  (dois inteiros por linha = uma aresta)
 *  - Linhas iniciadas com '#' ou '%' são ignoradas (comentários)
 *  - Linhas em branco são ignoradas
 *
 * Os datasets do artigo (Fb_Pages, facebook-combined, soc-wiki-vote,
 * ca-netscience) vêm do networkrepository.com e usam esse formato.
 *
 * Uso:
 *   Graph g = GraphReader.fromFile("datasets/ca-netscience.edges");
 */
public class GraphReader {

    private GraphReader() {}

    /**
     * Lê um arquivo de lista de arestas e constrói o grafo.
     * @param filePath caminho para o arquivo .edges ou .txt
     * @return grafo construído
     * @throws IOException se o arquivo não for encontrado ou tiver erro de leitura
     */
    public static Graph fromFile(String filePath) throws IOException {
        Graph graph = new Graph();
        int linesRead = 0;
        int edgesAdded = 0;
        int skipped = 0;

        try (BufferedReader reader = Files.newBufferedReader(Paths.get(filePath))) {
            String line;
            while ((line = reader.readLine()) != null) {
                linesRead++;
                line = line.trim();

                // Ignora linhas vazias e comentários
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("%")) {
                    skipped++;
                    continue;
                }

                // Algumas edge-lists têm 3 colunas (u v peso) — ignoramos o peso
                String[] parts = line.split("\\s+");
                if (parts.length < 2) {
                    skipped++;
                    continue;
                }

                try {
                    int u = Integer.parseInt(parts[0]);
                    int v = Integer.parseInt(parts[1]);
                    graph.addEdge(u, v);
                    edgesAdded++;
                } catch (NumberFormatException e) {
                    // Cabeçalhos como "# Nodes: 379 Edges: 914" caem aqui
                    skipped++;
                }
            }
        }

        System.out.printf("[GraphReader] Arquivo: %s%n", filePath);
        System.out.printf("  Linhas lidas: %d | Arestas adicionadas: %d | Linhas ignoradas: %d%n",
                linesRead, edgesAdded, skipped);
        System.out.printf("  Resultado: %s%n", graph);

        return graph;
    }

    /**
     * Cria o grafo-exemplo do artigo (Fig. 1): 12 nós, 13 arestas.
     *
     * Arestas conforme a FIGURA 1 do artigo (a Tabela 5 contém typos
     * nos graus de v7, v8, v10 e v11 — a figura é a fonte correta).
     * Esta topologia reproduz exatamente os valores de CLC e ICDC
     * do exemplo manual da p.5 do artigo:
     *   CLC(8)=1/3, CLC(9)=2/3, CLC(10)=1/3, CLC(11)=1
     *   ICDC(2) = 0.741
     *
     * Ponto-chave: existe um triângulo {9,10,11} no canto
     * superior-direito da Fig.1. Não existe aresta 7-8.
     */
    public static Graph toyNetwork() {
        Graph g = new Graph();
        int[][] edges = {
            {1, 2}, {2, 3}, {2, 4}, {2, 5},
            {5, 6}, {6, 7}, {6, 8},
            {8, 9}, {8, 10},
            {9, 10}, {9, 11}, {10, 11},
            {10, 12}
        };
        for (int[] e : edges) {
            g.addEdge(e[0], e[1]);
        }
        System.out.println("[GraphReader] Toy network carregado: " + g);
        return g;
    }
}
