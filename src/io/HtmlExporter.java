package io;

import model.Graph;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Exporta o grafo + métricas como uma página HTML standalone usando
 * Cytoscape.js (via CDN). Os dados ficam embutidos no próprio HTML —
 * não precisa servidor, basta abrir o arquivo no navegador.
 *
 * Recursos da visualização:
 *  - Botões para alternar entre DC / CLC / ISC / ICDC
 *  - Tamanho do nó proporcional à métrica selecionada
 *  - Top-3 da métrica em azul, restante em cinza
 *  - Hover mostra todos os valores (DC, CLC, ISC, ICDC, grau)
 *  - Painel lateral lista o top-3 da métrica atual
 *  - (Opcional) Animação SIR com Play/Pause/Reset/slider
 *
 * Posicionamento:
 *  - Se `positions` for fornecido, usa layout 'preset' (posições fixas)
 *  - Caso contrário, usa layout 'cose' force-directed (built-in)
 */
public class HtmlExporter {

    private HtmlExporter() {}

    /**
     * Dados de uma simulação SIR pré-computada para animar no HTML.
     * Cada frame é uma string com 1 char por nó (na ordem de `nodeOrder`):
     *   'S' = susceptible, 'I' = infected, 'R' = recovered.
     */
    public static class SirAnimation {
        public final List<String> frames;     // tamanho = timeSteps + 1
        public final List<Integer> nodeOrder; // ids dos nós, na ordem dos chars das frames
        public final List<Integer> seeds;     // sementes iniciais
        public final double beta;
        public final double gamma;
        public final double avgFinalReach;    // F(40) médio sobre N iterações (artigo Figs.3-5)

        public SirAnimation(List<String> frames, List<Integer> nodeOrder,
                            List<Integer> seeds, double beta, double gamma,
                            double avgFinalReach) {
            this.frames = frames;
            this.nodeOrder = nodeOrder;
            this.seeds = seeds;
            this.beta = beta;
            this.gamma = gamma;
            this.avgFinalReach = avgFinalReach;
        }

        // Compat: construtor antigo (avgFinalReach = NaN, indica não computado)
        public SirAnimation(List<String> frames, List<Integer> nodeOrder,
                            List<Integer> seeds, double beta, double gamma) {
            this(frames, nodeOrder, seeds, beta, gamma, Double.NaN);
        }
    }

    /**
     * Gera o arquivo HTML (sem animação SIR).
     */
    public static Path export(
            Graph graph,
            Map<Integer, Double> dc,
            Map<Integer, Double> clc,
            Map<Integer, Double> isc,
            Map<Integer, Double> icdc,
            Map<Integer, int[]> positions,
            String title,
            Path out) throws IOException {
        return export(graph, dc, clc, isc, icdc, positions, title, null, out);
    }

    /**
     * Gera o arquivo HTML, com animação SIR opcional (trace único).
     * Wrapper para a versão multi-trace, usando "icdc" como chave default.
     */
    public static Path export(
            Graph graph,
            Map<Integer, Double> dc,
            Map<Integer, Double> clc,
            Map<Integer, Double> isc,
            Map<Integer, Double> icdc,
            Map<Integer, int[]> positions,
            String title,
            SirAnimation sirAnim,
            Path out) throws IOException {
        Map<String, SirAnimation> map = null;
        if (sirAnim != null) {
            map = new LinkedHashMap<>();
            map.put("icdc", sirAnim);
        }
        return export(graph, dc, clc, isc, icdc, positions, title, map, "icdc", out);
    }

    /**
     * Gera o arquivo HTML, com múltiplas animações SIR (uma por estratégia de seed).
     *
     * @param sirAnims        mapa nome → trace (ex.: {"icdc": ..., "clc": ...}). Null = sem SIR.
     * @param defaultSirKey   chave do trace que aparece como default ao abrir a página.
     */
    public static Path export(
            Graph graph,
            Map<Integer, Double> dc,
            Map<Integer, Double> clc,
            Map<Integer, Double> isc,
            Map<Integer, Double> icdc,
            Map<Integer, int[]> positions,
            String title,
            Map<String, SirAnimation> sirAnims,
            String defaultSirKey,
            Path out) throws IOException {

        String json = buildEmbeddedJson(graph, dc, clc, isc, icdc, positions);
        boolean hasPositions = positions != null;
        boolean hasSir = sirAnims != null && !sirAnims.isEmpty();

        SirAnimation defaultAnim = hasSir ? sirAnims.get(defaultSirKey) : null;
        if (hasSir && defaultAnim == null) {
            throw new IllegalArgumentException(
                "defaultSirKey \"" + defaultSirKey + "\" não encontrado em sirAnims. " +
                "Chaves disponíveis: " + sirAnims.keySet());
        }
        String html = HTML_TEMPLATE
                .replace("{{TITLE}}", escapeHtml(title))
                .replace("{{DATA_JSON}}", json)
                .replace("{{LAYOUT}}", hasPositions ? "preset" : "cose")
                .replace("{{SIR_TOOLBAR}}", hasSir ? buildSirToolbar(defaultAnim) : "")
                .replace("{{SIR_DATA_JS}}", buildSirDataJs(sirAnims, defaultSirKey));

        Path parent = out.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(out, html);
        return out.toAbsolutePath();
    }

    // =========================================================================
    // Construção do bloco SIR (HTML + JS)
    // =========================================================================

    private static String buildSirToolbar(SirAnimation defaultSir) {
        int totalSteps = defaultSir.frames.size() - 1;
        return String.format(Locale.ROOT, """
                  <div id="sir-toolbar">
                    <span class="label">Animação SIR:</span>
                    <button id="sir-play" class="metric-btn">▶ Play</button>
                    <button id="sir-pause" class="metric-btn">⏸ Pause</button>
                    <button id="sir-reset" class="metric-btn">⏮ Reset</button>
                    <span class="label" style="margin-left:10px">t =</span>
                    <input type="range" id="sir-step" min="0" max="%d" value="0" style="flex:1; max-width:280px">
                    <span id="sir-time" style="font-family:monospace;font-weight:600;min-width:32px;text-align:right">0</span>
                    <span style="color:#64748b">/ %d</span>
                    <span id="sir-counts" style="font-family:monospace;font-size:12px;color:#475569;margin-left:6px">S=· I=· R=·</span>
                    <span id="sir-meta" style="color:#64748b;font-size:11px;margin-left:auto"></span>
                  </div>""",
                totalSteps, totalSteps);
    }

    private static String buildSirDataJs(Map<String, SirAnimation> sirAnims, String defaultKey) {
        if (sirAnims == null || sirAnims.isEmpty()) {
            return "const SIR_TRACES = null;\n    const SIR_NODE_ORDER = null;\n    let currentSirTrace = null;";
        }
        StringBuilder sb = new StringBuilder(2048);
        sb.append("const SIR_TRACES = {\n");
        boolean first = true;
        for (Map.Entry<String, SirAnimation> entry : sirAnims.entrySet()) {
            SirAnimation sir = entry.getValue();
            if (!first) sb.append(",\n");
            first = false;
            sb.append("      \"").append(entry.getKey()).append("\": { frames: [");
            for (int i = 0; i < sir.frames.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append('"').append(sir.frames.get(i)).append('"');
            }
            sb.append("], seeds: [");
            for (int i = 0; i < sir.seeds.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(sir.seeds.get(i));
            }
            sb.append(String.format(Locale.ROOT, "], beta: %.4f, gamma: %.4f, avgReach: %.4f }",
                    sir.beta, sir.gamma,
                    Double.isNaN(sir.avgFinalReach) ? -1.0 : sir.avgFinalReach));
        }
        sb.append("\n    };\n    const SIR_NODE_ORDER = [");
        SirAnimation anyTrace = sirAnims.values().iterator().next();
        for (int i = 0; i < anyTrace.nodeOrder.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(anyTrace.nodeOrder.get(i));
        }
        sb.append("];\n    let currentSirTrace = \"").append(defaultKey).append("\";");
        return sb.toString();
    }

    // =========================================================================
    // Construção do JSON embutido
    // =========================================================================

    private static String buildEmbeddedJson(
            Graph graph,
            Map<Integer, Double> dc,
            Map<Integer, Double> clc,
            Map<Integer, Double> isc,
            Map<Integer, Double> icdc,
            Map<Integer, int[]> positions) {

        StringBuilder sb = new StringBuilder(2048);
        sb.append("{\n  \"nodes\": [\n");

        List<Integer> nodes = new ArrayList<>(graph.getNodes());
        Collections.sort(nodes);

        for (int i = 0; i < nodes.size(); i++) {
            int v = nodes.get(i);
            sb.append("    { \"data\": { ");
            sb.append("\"id\": \"n").append(v).append("\", ");
            sb.append("\"label\": \"").append(v).append("\", ");
            sb.append("\"degree\": ").append(graph.getDegree(v)).append(", ");
            sb.append("\"dc\": ").append(fmt(dc.get(v))).append(", ");
            sb.append("\"clc\": ").append(fmt(clc.get(v))).append(", ");
            sb.append("\"isc\": ").append(fmt(isc.get(v))).append(", ");
            sb.append("\"icdc\": ").append(fmt(icdc.get(v)));
            sb.append(" }");

            if (positions != null && positions.containsKey(v)) {
                int[] xy = positions.get(v);
                sb.append(", \"position\": { \"x\": ").append(xy[0])
                  .append(", \"y\": ").append(xy[1]).append(" }");
            }

            sb.append(" }");
            if (i < nodes.size() - 1) sb.append(",");
            sb.append("\n");
        }

        sb.append("  ],\n  \"edges\": [\n");

        // Itera arestas garantindo u < v para não duplicar (lista de adjacência tem ambos os sentidos)
        List<int[]> edges = new ArrayList<>();
        for (int u : nodes) {
            for (int neighbor : graph.getNeighbors(u)) {
                if (u < neighbor) edges.add(new int[]{u, neighbor});
            }
        }
        edges.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));

        for (int i = 0; i < edges.size(); i++) {
            int[] e = edges.get(i);
            sb.append("    { \"data\": { ");
            sb.append("\"id\": \"e").append(e[0]).append("-").append(e[1]).append("\", ");
            sb.append("\"source\": \"n").append(e[0]).append("\", ");
            sb.append("\"target\": \"n").append(e[1]).append("\"");
            sb.append(" } }");
            if (i < edges.size() - 1) sb.append(",");
            sb.append("\n");
        }

        sb.append("  ]\n}");
        return sb.toString();
    }

    /** Formata double com ponto decimal independente de Locale do sistema. */
    private static String fmt(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "0";
        return String.format(Locale.ROOT, "%.6f", v);
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    // =========================================================================
    // Template HTML — Cytoscape.js via CDN, dados embutidos
    // =========================================================================

    private static final String HTML_TEMPLATE = """
            <!DOCTYPE html>
            <html lang="pt-BR">
            <head>
              <meta charset="UTF-8">
              <title>{{TITLE}}</title>
              <script src="https://unpkg.com/cytoscape@3.28.1/dist/cytoscape.min.js"></script>
              <style>
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  font-family: -apple-system, "Segoe UI", Roboto, sans-serif;
                  background: #f8fafc;
                  color: #1e293b;
                  display: flex;
                  flex-direction: column;
                  height: 100vh;
                  overflow: hidden;
                }
                #header {
                  padding: 14px 20px;
                  background: #1e293b;
                  color: white;
                  border-bottom: 3px solid #2563eb;
                  display: flex;
                  justify-content: space-between;
                  align-items: center;
                  gap: 16px;
                }
                #header .header-text { flex: 1; min-width: 0; }
                #header h1 { margin: 0; font-size: 18px; font-weight: 600; }
                #header .subtitle { font-size: 12px; opacity: 0.7; margin-top: 4px; }
                .tour-btn {
                  background: #2563eb;
                  color: white;
                  border: none;
                  padding: 10px 18px;
                  border-radius: 6px;
                  cursor: pointer;
                  font-size: 13px;
                  font-weight: 600;
                  white-space: nowrap;
                  transition: background 0.15s;
                  flex-shrink: 0;
                }
                .tour-btn:hover { background: #1d4ed8; }
                .tour-btn:active { background: #1e40af; }
                #toolbar {
                  padding: 12px 20px;
                  background: white;
                  border-bottom: 1px solid #e2e8f0;
                  display: flex;
                  gap: 8px;
                  align-items: center;
                  flex-wrap: wrap;
                }
                #toolbar .label { font-weight: 600; color: #475569; font-size: 13px; }
                .metric-btn {
                  padding: 6px 14px;
                  border: 1px solid #cbd5e1;
                  background: white;
                  color: #475569;
                  border-radius: 6px;
                  cursor: pointer;
                  font-size: 13px;
                  font-weight: 500;
                  transition: all 0.15s;
                }
                .metric-btn:hover { background: #f1f5f9; }
                .metric-btn.active {
                  background: #2563eb;
                  color: white;
                  border-color: #2563eb;
                }
                .metric-btn:disabled {
                  opacity: 0.45;
                  cursor: not-allowed;
                  background: white;
                }
                .metric-btn:disabled:hover { background: white; }
                .metric-btn:focus-visible,
                .tour-btn:focus-visible,
                .tour-nav-btn:focus-visible,
                #tour-skip:focus-visible {
                  outline: 2px solid #2563eb;
                  outline-offset: 2px;
                }
                #top3-list li .nval,
                #sir-counts,
                #sir-time,
                #tooltip .tval {
                  font-variant-numeric: tabular-nums;
                }
                #main {
                  display: flex;
                  flex: 1;
                  min-height: 0;
                  position: relative;
                }
                #tour-banner {
                  position: absolute;
                  top: 18px;
                  left: 50%;
                  transform: translateX(-50%);
                  background: white;
                  border: 1px solid #2563eb;
                  border-left: 4px solid #2563eb;
                  border-radius: 6px;
                  padding: 12px 16px;
                  box-shadow: 0 8px 28px rgba(0,0,0,0.18);
                  display: none;
                  gap: 14px;
                  align-items: center;
                  z-index: 800;
                  max-width: 720px;
                  width: calc(100% - 80px);
                  font-size: 13px;
                  color: #1e293b;
                  line-height: 1.45;
                }
                #tour-banner.visible {
                  display: flex;
                  animation: tourSlideIn 0.25s ease-out;
                }
                @keyframes tourSlideIn {
                  from { opacity: 0; transform: translate(-50%, -10px); }
                  to   { opacity: 1; transform: translate(-50%, 0); }
                }
                #tour-text { flex: 1; min-width: 200px; }
                #tour-text b { color: #2563eb; }
                #tour-banner .tour-controls {
                  display: flex;
                  gap: 6px;
                  align-items: center;
                  flex-shrink: 0;
                }
                #tour-progress {
                  font-family: "SF Mono", Consolas, monospace;
                  font-size: 11px;
                  color: #64748b;
                  white-space: nowrap;
                  margin-right: 4px;
                }
                .tour-nav-btn {
                  padding: 6px 12px;
                  border: 1px solid #cbd5e1;
                  background: white;
                  color: #475569;
                  border-radius: 4px;
                  cursor: pointer;
                  font-size: 12px;
                  font-weight: 500;
                }
                .tour-nav-btn:hover { background: #f1f5f9; }
                .tour-nav-btn.primary {
                  background: #2563eb;
                  color: white;
                  border-color: #2563eb;
                }
                .tour-nav-btn.primary:hover { background: #1d4ed8; }
                .tour-nav-btn:disabled {
                  background: #f1f5f9;
                  color: #cbd5e1;
                  border-color: #e2e8f0;
                  cursor: not-allowed;
                }
                #tour-skip {
                  padding: 6px 12px;
                  border: 1px solid #cbd5e1;
                  background: white;
                  color: #64748b;
                  border-radius: 4px;
                  cursor: pointer;
                  font-size: 12px;
                  font-weight: 500;
                }
                #tour-skip:hover { background: #f1f5f9; color: #475569; }
                body.tour-active #toolbar,
                body.tour-active #sir-toolbar,
                body.tour-active #sidepanel {
                  pointer-events: none;
                  opacity: 0.55;
                  transition: opacity 0.2s;
                }
                #cy {
                  flex: 1;
                  background: white;
                  border-right: 1px solid #e2e8f0;
                  box-shadow: inset 0 0 0 1px #e2e8f0;
                }
                #sidepanel {
                  width: 300px;
                  padding: 18px;
                  background: white;
                  overflow-y: auto;
                }
                #sidepanel h3 {
                  margin: 0 0 10px 0;
                  font-size: 14px;
                  color: #1e293b;
                  text-transform: uppercase;
                  letter-spacing: 0.5px;
                }
                #sidepanel .section { margin-bottom: 22px; }
                #top3-list {
                  list-style: none;
                  padding: 0;
                  margin: 0;
                }
                #top3-list li {
                  padding: 10px 12px;
                  background: #eff6ff;
                  border-left: 3px solid #2563eb;
                  margin-bottom: 6px;
                  border-radius: 4px;
                  font-size: 13px;
                  display: flex;
                  justify-content: space-between;
                }
                #top3-list li .nval {
                  font-family: "SF Mono", Consolas, monospace;
                  color: #475569;
                }
                #top3-list li .nrank {
                  font-weight: 700;
                  color: #2563eb;
                  margin-right: 8px;
                }
                .legend-item {
                  display: flex;
                  align-items: center;
                  gap: 8px;
                  font-size: 12px;
                  color: #475569;
                  margin: 6px 0;
                }
                .legend-dot {
                  width: 14px;
                  height: 14px;
                  border-radius: 50%;
                }
                #tooltip {
                  position: fixed;
                  background: white;
                  border: 1px solid #cbd5e1;
                  padding: 10px 14px;
                  border-radius: 6px;
                  box-shadow: 0 4px 12px rgba(0,0,0,0.12);
                  pointer-events: none;
                  visibility: hidden;
                  opacity: 0;
                  z-index: 1000;
                  font-size: 12px;
                  font-family: "SF Mono", Consolas, monospace;
                  transition: opacity 0.15s;
                }
                #tooltip.visible { visibility: visible; opacity: 1; }
                #tooltip .ttitle {
                  font-weight: 700;
                  color: #1e293b;
                  margin-bottom: 6px;
                  border-bottom: 1px solid #e2e8f0;
                  padding-bottom: 4px;
                  font-family: -apple-system, "Segoe UI", Roboto, sans-serif;
                }
                #tooltip .trow {
                  display: flex;
                  justify-content: space-between;
                  gap: 16px;
                }
                #tooltip .tlabel { color: #64748b; }
                #tooltip .tval { color: #1e293b; font-weight: 600; }
                #tooltip .thi { color: #2563eb; }
                #sir-toolbar {
                  padding: 10px 20px;
                  background: #f1f5f9;
                  border-bottom: 1px solid #e2e8f0;
                  display: flex;
                  gap: 8px;
                  align-items: center;
                  flex-wrap: wrap;
                }
                #sir-toolbar .label { font-weight: 600; color: #475569; font-size: 13px; }
                #sir-step {
                  -webkit-appearance: none;
                  appearance: none;
                  height: 6px;
                  background: #cbd5e1;
                  border-radius: 3px;
                  outline: none;
                }
                #sir-step::-webkit-slider-thumb {
                  -webkit-appearance: none;
                  appearance: none;
                  width: 16px;
                  height: 16px;
                  border-radius: 50%;
                  background: #2563eb;
                  cursor: pointer;
                }
                #sir-step::-moz-range-thumb {
                  width: 16px;
                  height: 16px;
                  border: none;
                  border-radius: 50%;
                  background: #2563eb;
                  cursor: pointer;
                }
              </style>
            </head>
            <body>
              <div id="header">
                <div class="header-text">
                  <h1>{{TITLE}}</h1>
                  <div class="subtitle">Ranqueamento de nós influentes em redes complexas · Chiranjeevi et al., IEEE Access 2023</div>
                </div>
                <button id="tour-btn" class="tour-btn">▶ Tour Guiado</button>
              </div>
              <div id="toolbar">
                <span class="label">Métrica ativa:</span>
                <button class="metric-btn active" data-metric="icdc">ICDC</button>
                <button class="metric-btn" data-metric="dc">DC</button>
                <button class="metric-btn" data-metric="clc">CLC</button>
                <button class="metric-btn" data-metric="isc">ISC</button>
              </div>
            {{SIR_TOOLBAR}}
              <div id="main">
                <div id="tour-banner">
                  <div id="tour-text"></div>
                  <div class="tour-controls">
                    <span id="tour-progress"></span>
                    <button id="tour-prev" class="tour-nav-btn">← Anterior</button>
                    <button id="tour-next" class="tour-nav-btn primary">Próximo →</button>
                    <button id="tour-skip">Pular</button>
                  </div>
                </div>
                <div id="cy"></div>
                <div id="sidepanel">
                  <div class="section">
                    <h3>Top-3 (<span id="metric-name">ICDC</span>)</h3>
                    <ol id="top3-list"></ol>
                  </div>
                  <div class="section">
                    <h3>Legenda</h3>
                    <div style="font-size:11px;color:#64748b;margin-bottom:6px">métrica:</div>
                    <div class="legend-item">
                      <div class="legend-dot" style="background:#2563eb"></div>
                      <span>Top-3 da métrica</span>
                    </div>
                    <div class="legend-item">
                      <div class="legend-dot" style="background:#94a3b8"></div>
                      <span>Demais nós</span>
                    </div>
                    <div style="font-size:11px;color:#64748b;margin:10px 0 6px 0">SIR (quando ativo):</div>
                    <div class="legend-item">
                      <div class="legend-dot" style="background:#94a3b8"></div>
                      <span>S — Susceptível</span>
                    </div>
                    <div class="legend-item">
                      <div class="legend-dot" style="background:#dc2626"></div>
                      <span>I — Infectado</span>
                    </div>
                    <div class="legend-item">
                      <div class="legend-dot" style="background:#16a34a"></div>
                      <span>R — Recuperado</span>
                    </div>
                    <div class="legend-item">
                      <span style="font-size:11px;color:#64748b">Tamanho do nó cresce com o valor da métrica</span>
                    </div>
                  </div>
                  <div class="section">
                    <h3>Stats do grafo</h3>
                    <div id="graph-stats" style="font-size:12px;color:#475569;line-height:1.7"></div>
                  </div>
                </div>
              </div>
              <div id="tooltip"></div>
              <script>
                const GRAPH_DATA = {{DATA_JSON}};
                const LAYOUT_NAME = "{{LAYOUT}}";
                {{SIR_DATA_JS}}

                const cy = cytoscape({
                  container: document.getElementById("cy"),
                  elements: {
                    nodes: GRAPH_DATA.nodes,
                    edges: GRAPH_DATA.edges
                  },
                  style: [
                    {
                      selector: "node",
                      style: {
                        "label": "data(label)",
                        "background-color": "#94a3b8",
                        "color": "white",
                        "text-valign": "center",
                        "text-halign": "center",
                        "font-weight": "700",
                        "font-size": "14px",
                        "border-width": 2,
                        "border-color": "#64748b",
                        "transition-property": "background-color, border-color, width, height",
                        "transition-duration": "0.25s"
                      }
                    },
                    {
                      selector: "node.top3",
                      style: {
                        "background-color": "#2563eb",
                        "border-color": "#1d4ed8"
                      }
                    },
                    {
                      selector: "node.sir-i",
                      style: {
                        "background-color": "#dc2626",
                        "border-color": "#991b1b"
                      }
                    },
                    {
                      selector: "node.sir-r",
                      style: {
                        "background-color": "#16a34a",
                        "border-color": "#15803d"
                      }
                    },
                    {
                      selector: "edge",
                      style: {
                        "width": 2,
                        "line-color": "#cbd5e1",
                        "curve-style": "bezier"
                      }
                    }
                  ],
                  layout: LAYOUT_NAME === "preset"
                    ? { name: "preset", padding: 40 }
                    : { name: "cose", animate: false, padding: 30, idealEdgeLength: 80 },
                  wheelSensitivity: 0.3,
                  minZoom: 0.4,
                  maxZoom: 3
                });

                const MIN_SIZE = 28;
                const MAX_SIZE = 64;
                let currentMetric = "icdc";

                function applyMetric(metric) {
                  currentMetric = metric;

                  // Sair do modo SIR ao trocar métrica: parar timer, limpar classes,
                  // resetar passo e zerar a UI do SIR para evitar leitura inconsistente.
                  sirPause();
                  sirStep = 0;
                  cy.nodes().removeClass("sir-i sir-r");
                  const sirStepEl   = document.getElementById("sir-step");
                  const sirTimeEl   = document.getElementById("sir-time");
                  const sirCountsEl = document.getElementById("sir-counts");
                  if (sirStepEl)   sirStepEl.value = 0;
                  if (sirTimeEl)   sirTimeEl.textContent = "0";
                  if (sirCountsEl) sirCountsEl.textContent = "S=· I=· R=·";

                  // Esconder tooltip que possa estar aberto com valores da métrica anterior
                  const tt = document.getElementById("tooltip");
                  if (tt) tt.classList.remove("visible");

                  const values = cy.nodes().map(n => n.data(metric)).filter(Number.isFinite);
                  if (values.length === 0) return;
                  const minV = Math.min(...values);
                  const maxV = Math.max(...values);
                  const range = (maxV - minV) || 1;

                  cy.nodes().forEach(n => {
                    const v = n.data(metric);
                    if (!Number.isFinite(v)) {
                      n.style({ width: MIN_SIZE, height: MIN_SIZE });
                      return;
                    }
                    const size = MIN_SIZE + ((v - minV) / range) * (MAX_SIZE - MIN_SIZE);
                    n.style({ width: size, height: size });
                  });

                  const sorted = cy.nodes().sort((a, b) => b.data(metric) - a.data(metric));
                  const top3 = sorted.slice(0, 3);
                  const top3Ids = new Set(top3.map(n => n.id()));
                  cy.nodes().forEach(n => {
                    if (top3Ids.has(n.id())) n.addClass("top3");
                    else n.removeClass("top3");
                  });

                  const list = document.getElementById("top3-list");
                  list.innerHTML = "";
                  top3.forEach((n, i) => {
                    const li = document.createElement("li");
                    li.innerHTML = `<span><span class="nrank">#${i + 1}</span>nó ${n.data("label")}</span>` +
                                   `<span class="nval">${formatVal(n.data(metric), metric)}</span>`;
                    list.appendChild(li);
                  });
                  document.getElementById("metric-name").textContent = metric.toUpperCase();

                  document.querySelectorAll(".metric-btn").forEach(b => {
                    b.classList.toggle("active", b.dataset.metric === metric);
                  });
                }

                function formatVal(v, metric) {
                  if (metric === "isc") return v.toFixed(1);
                  return v.toFixed(4);
                }

                document.querySelectorAll(".metric-btn").forEach(btn => {
                  btn.addEventListener("click", () => applyMetric(btn.dataset.metric));
                });

                // Tooltip on hover
                const tooltip = document.getElementById("tooltip");
                cy.on("mouseover", "node", e => {
                  const n = e.target;
                  const isTop = n.hasClass("top3");
                  tooltip.innerHTML = `
                    <div class="ttitle ${isTop ? 'thi' : ''}">Nó ${n.data("label")}${isTop ? ' &nbsp;★ top-3' : ''}</div>
                    <div class="trow"><span class="tlabel">grau</span><span class="tval">${n.data("degree")}</span></div>
                    <div class="trow"><span class="tlabel">DC</span><span class="tval">${n.data("dc").toFixed(4)}</span></div>
                    <div class="trow"><span class="tlabel">CLC</span><span class="tval">${n.data("clc").toFixed(4)}</span></div>
                    <div class="trow"><span class="tlabel">ISC</span><span class="tval">${n.data("isc").toFixed(2)}</span></div>
                    <div class="trow"><span class="tlabel">ICDC</span><span class="tval">${n.data("icdc").toFixed(4)}</span></div>
                  `;
                  tooltip.classList.add("visible");
                });
                cy.on("mousemove", "node", e => {
                  const ev = e.originalEvent;
                  if (!ev) return;
                  const tw = tooltip.offsetWidth;
                  const th = tooltip.offsetHeight;
                  let x = ev.clientX + 14;
                  let y = ev.clientY + 14;
                  if (x + tw > window.innerWidth)  x = ev.clientX - tw - 14;
                  if (y + th > window.innerHeight) y = ev.clientY - th - 14;
                  tooltip.style.left = x + "px";
                  tooltip.style.top  = y + "px";
                });
                cy.on("mouseout", "node", () => { tooltip.classList.remove("visible"); });

                // Stats panel
                const statsEl = document.getElementById("graph-stats");
                const nNodes = GRAPH_DATA.nodes.length;
                const nEdges = GRAPH_DATA.edges.length;
                statsEl.innerHTML =
                  `<div>nós: <b>${nNodes}</b></div>` +
                  `<div>arestas: <b>${nEdges}</b></div>` +
                  `<div>layout: <b>${LAYOUT_NAME}</b></div>`;

                // ===== Animação SIR (multi-trace) =====
                let sirStep = 0;
                let sirInterval = null;
                const SIR_FRAME_MS = 350;

                function sirCurrentTrace() {
                  if (!SIR_TRACES || !currentSirTrace) return null;
                  return SIR_TRACES[currentSirTrace] || null;
                }

                function sirCurrentFrames() {
                  const t = sirCurrentTrace();
                  return t ? t.frames : null;
                }

                function sirHasData() {
                  return sirCurrentFrames() !== null && SIR_NODE_ORDER !== null;
                }

                function updateSirMeta() {
                  const t = sirCurrentTrace();
                  const el = document.getElementById("sir-meta");
                  if (!el || !t) return;
                  el.textContent = "β=" + t.beta.toFixed(2)
                                 + ", γ=" + t.gamma.toFixed(2)
                                 + ", sementes=[" + t.seeds.join(", ") + "] ("
                                 + currentSirTrace.toUpperCase() + " top-3)";
                }

                function sirSetTrace(name) {
                  if (!SIR_TRACES || !SIR_TRACES[name]) return;
                  if (currentSirTrace !== name) {
                    sirPause();
                    currentSirTrace = name;
                    sirStep = 0;
                  }
                  updateSirMeta();
                }

                function sirReachCount(name) {
                  if (!SIR_TRACES || !SIR_TRACES[name]) return 0;
                  const trace = SIR_TRACES[name];
                  const finalFrame = trace.frames[trace.frames.length - 1];
                  let count = 0;
                  for (const c of finalFrame) if (c !== "S") count++;
                  return count;
                }

                function sirEscapedNodes(name) {
                  if (!SIR_TRACES || !SIR_TRACES[name] || !SIR_NODE_ORDER) return [];
                  const trace = SIR_TRACES[name];
                  const finalFrame = trace.frames[trace.frames.length - 1];
                  const escaped = [];
                  for (let i = 0; i < SIR_NODE_ORDER.length; i++) {
                    if (finalFrame.charAt(i) === "S") escaped.push(SIR_NODE_ORDER[i]);
                  }
                  return escaped;
                }

                function sirAvgReach(name) {
                  if (!SIR_TRACES || !SIR_TRACES[name]) return -1;
                  return SIR_TRACES[name].avgReach;
                }

                function sirApplyFrame(t) {
                  const frames = sirCurrentFrames();
                  if (!frames) return;
                  if (t < 0 || t >= frames.length) return;
                  sirStep = t;
                  const frame = frames[t];
                  cy.nodes().removeClass("top3 sir-i sir-r");
                  let s = 0, inf = 0, r = 0;
                  for (let i = 0; i < SIR_NODE_ORDER.length; i++) {
                    const node = cy.getElementById("n" + SIR_NODE_ORDER[i]);
                    if (node.empty()) continue;
                    const ch = frame.charAt(i);
                    if (ch === "I") { node.addClass("sir-i"); inf++; }
                    else if (ch === "R") { node.addClass("sir-r"); r++; }
                    else { s++; }
                  }
                  const stepEl   = document.getElementById("sir-step");
                  const timeEl   = document.getElementById("sir-time");
                  const countsEl = document.getElementById("sir-counts");
                  if (stepEl)   stepEl.value = t;
                  if (timeEl)   timeEl.textContent = t;
                  if (countsEl) countsEl.textContent = `S=${s} I=${inf} R=${r}`;
                }

                // Mantém os botões Play/Pause coerentes com o estado da animação:
                // só um deles fica habilitado por vez. Evita o usuário clicar em Pause
                // achando que está quebrado quando nada está rodando.
                function updateSirButtonStates() {
                  const playBtn = document.getElementById("sir-play");
                  const pauseBtn = document.getElementById("sir-pause");
                  if (!playBtn || !pauseBtn) return;
                  const playing = sirInterval !== null;
                  playBtn.disabled = playing;
                  pauseBtn.disabled = !playing;
                }

                function sirPlay() {
                  const frames = sirCurrentFrames();
                  if (!frames) return;
                  if (sirInterval) return;
                  if (sirStep >= frames.length - 1) sirStep = -1;
                  sirInterval = setInterval(() => {
                    const fr = sirCurrentFrames();
                    if (!fr || sirStep >= fr.length - 1) {
                      clearInterval(sirInterval);
                      sirInterval = null;
                      updateSirButtonStates();
                      return;
                    }
                    sirApplyFrame(sirStep + 1);
                  }, SIR_FRAME_MS);
                  updateSirButtonStates();
                }

                function sirPause() {
                  if (sirInterval) { clearInterval(sirInterval); sirInterval = null; }
                  updateSirButtonStates();
                }

                function sirReset() {
                  // Semântica de rewind: volta para t=0 mostrando as sementes infectadas.
                  // Para SAIR do modo SIR, clicar em qualquer botão de métrica.
                  sirPause();
                  if (sirHasData()) {
                    sirApplyFrame(0);
                  } else {
                    sirStep = 0;
                    cy.nodes().removeClass("sir-i sir-r");
                    applyMetric(currentMetric);
                  }
                }

                if (sirHasData()) {
                  document.getElementById("sir-play").addEventListener("click", sirPlay);
                  document.getElementById("sir-pause").addEventListener("click", sirPause);
                  document.getElementById("sir-reset").addEventListener("click", sirReset);
                  document.getElementById("sir-step").addEventListener("input", e => {
                    sirPause();
                    sirApplyFrame(parseInt(e.target.value, 10));
                  });
                  updateSirMeta();
                  updateSirButtonStates();
                }

                // ===== Tour Guiado (manual: Próximo/Anterior) =====
                // Cada beat é IDEMPOTENTE: a ação seta o estado completo do canvas/SIR,
                // sem depender de beats anteriores. Permite Anterior/Próximo livre.
                // text pode ser string ou função () => string (para conteúdo dinâmico).
                const TOUR_BEATS = [
                  // ── Apresentação do grafo ──────────────────────────────────────
                  { text: "Visualização do toy network do artigo: <b>12 nós conectados por 13 arestas</b>. Vamos ver como cada métrica identifica os nós mais influentes.",
                    action: () => { sirPause(); applyMetric("icdc"); } },

                  // ── Cada métrica, em linguagem direta ──────────────────────────
                  { text: "<b>DC</b> (Degree Centrality) conta apenas o número de vizinhos diretos. Top-3 (em azul): os nós com mais conexões. É a métrica mais simples possível.",
                    action: () => { sirPause(); applyMetric("dc"); } },
                  { text: "<b>CLC</b> (Clustering Coefficient) mede densidade local: quantos dos meus vizinhos são vizinhos entre si? Top-3 ficam na região com triângulos.",
                    action: () => { sirPause(); applyMetric("clc"); } },
                  { text: "<b>ISC</b> (Isolating Centrality) destaca articuladores — nós que ligam folhas (nós com apenas 1 vizinho) ao resto do grafo.",
                    action: () => { sirPause(); applyMetric("isc"); } },
                  { text: "<b>ICDC</b> é a métrica que o artigo propõe: combina articulação (ISC), densidade local (CLC) e proximidade aos demais nós numa única pontuação. Identifica os melhores pontos de partida para propagar uma informação ou epidemia.",
                    action: () => { sirPause(); applyMetric("icdc"); } },

                  // ── Setup da comparação ────────────────────────────────────────
                  { text: "Detalhe importante: <b>DC, ISC e ICDC</b> escolhem o mesmo conjunto {10, 2, 6} — os articuladores. Só <b>CLC</b> diverge, escolhendo {11, 9, 8} — o cluster denso à direita.",
                    action: () => { sirPause(); applyMetric("icdc"); } },
                  { text: "Pergunta central: qual estratégia espalha melhor uma propagação? Vamos testar com simulação SIR (epidemia), começando pelos nós iniciais (sementes) de cada métrica.",
                    action: () => { sirPause(); applyMetric("icdc"); } },

                  // ── Estratégia 1: articuladores (ICDC) ─────────────────────────
                  { text: "<b>Estratégia 1: articuladores</b> (sementes ICDC = {10, 2, 6}). Animação rodando — observe a propagação alcançar rapidamente os dois lados do grafo a partir dos articuladores.",
                    action: () => { applyMetric("icdc"); sirSetTrace("icdc"); sirPause(); sirApplyFrame(0); sirPlay(); } },
                  { text: () => {
                      const frame = SIR_TRACES["icdc"].frames[5];
                      const inf = (frame.match(/I/g) || []).length;
                      return `Pico da epidemia em <b>t=5</b>: ${inf} nós simultaneamente infectados (vermelho). A onda dominou o cluster da direita; o lado esquerdo ainda está intacto, mas o articulador 2 já está infectado e pronto para fazer o salto.`;
                    },
                    action: () => { applyMetric("icdc"); sirSetTrace("icdc"); sirPause(); sirApplyFrame(5); } },
                  { text: () => {
                      const escaped = sirEscapedNodes("icdc");
                      const list = escaped.length ? escaped.join(" e ") : "nenhum";
                      return `Estado final dos articuladores (t=40): <b>${sirReachCount("icdc")} de 12 nós alcançados</b>. Folhas que escaparam: ${list}.`;
                    },
                    action: () => { applyMetric("icdc"); sirSetTrace("icdc"); sirPause(); sirApplyFrame(40); } },

                  // ── Estratégia 2: cluster denso (CLC) ──────────────────────────
                  { text: "<b>Estratégia 2: cluster denso</b> (sementes CLC = {11, 9, 8}). Mesma simulação, sementes diferentes — vamos ver se conseguem alcançar o lado esquerdo do grafo.",
                    action: () => { applyMetric("clc"); sirSetTrace("clc"); sirPause(); sirApplyFrame(0); sirPlay(); } },
                  { text: "Sementes concentradas no canto direito. A infecção veio de 8 → 6 e chegou ao articulador central (nó 6, atualmente <b>vermelho</b>); o nó 8 já <b>recuperou</b>. Para alcançar o lado esquerdo ainda precisa cruzar <b>6 → 5 → 2</b>.",
                    action: () => { applyMetric("clc"); sirSetTrace("clc"); sirPause(); sirApplyFrame(15); } },
                  { text: () => {
                      const escaped = sirEscapedNodes("clc");
                      const list = escaped.length ? escaped.join(" e ") : "nenhum";
                      return `Estado final do cluster denso (t=40): <b>${sirReachCount("clc")} de 12 nós alcançados</b>. Nós que escaparam: ${list}.`;
                    },
                    action: () => { applyMetric("clc"); sirSetTrace("clc"); sirPause(); sirApplyFrame(40); } },

                  // ── Conclusão (com média sobre 100 iterações para diferenciar estatisticamente) ──
                  { text: () => {
                      const ai = sirAvgReach("icdc"), ac = sirAvgReach("clc");
                      const escIcdc = sirEscapedNodes("icdc").join(", ");
                      const escClc  = sirEscapedNodes("clc").join(", ");
                      const single = `Nesta simulação as duas estratégias empataram em ${sirReachCount("icdc")}/12, mas em <b>regiões diferentes</b>: ICDC deixou {${escIcdc}} de fora (folhas adjacentes às sementes — vizinhos diretos que escaparam pela aleatoriedade do β); CLC deixou {${escClc}} de fora (folhas no canto esquerdo, oposto às sementes).`;
                      const avg = (ai > 0 && ac > 0)
                        ? `Repetindo a simulação <b>100 vezes</b>, a vantagem aparece: ICDC alcança ${ai.toFixed(2)} nós em média, CLC alcança ${ac.toFixed(2)} (diferença de ${(ai-ac).toFixed(2)} nós).`
                        : "";
                      return `<b>Conclusão:</b> ${single} ${avg} Esse é o experimento das Figs. 3-5 do artigo — articuladores espalham mais consistentemente que clusters densos.`;
                    },
                    action: () => { applyMetric("icdc"); sirSetTrace("icdc"); sirPause(); sirApplyFrame(40); } }
                ];

                let tourActive = false;
                let tourStep = -1;

                function setTourLockedSections(locked) {
                  // 'inert' bloqueia mouse + teclado + foco; mais robusto que pointer-events
                  ["toolbar", "sir-toolbar", "sidepanel"].forEach(id => {
                    const el = document.getElementById(id);
                    if (!el) return;
                    if (locked) el.setAttribute("inert", "");
                    else el.removeAttribute("inert");
                  });
                }

                function tourGoTo(idx) {
                  if (idx < 0 || idx >= TOUR_BEATS.length) return;
                  // Garante que cada beat começa em estado limpo, mesmo com cliques rápidos
                  // de Próximo/Anterior. Cada beat reinicia o que precisa via beat.action().
                  sirPause();
                  tourStep = idx;
                  const beat = TOUR_BEATS[idx];
                  if (beat.action) beat.action();
                  const text = (typeof beat.text === "function") ? beat.text() : beat.text;
                  document.getElementById("tour-text").innerHTML = text;
                  document.getElementById("tour-progress").textContent =
                    (idx + 1) + "/" + TOUR_BEATS.length;

                  const prevBtn = document.getElementById("tour-prev");
                  const nextBtn = document.getElementById("tour-next");
                  prevBtn.disabled = (idx === 0);
                  if (idx === TOUR_BEATS.length - 1) {
                    nextBtn.textContent = "Encerrar ✓";
                  } else {
                    nextBtn.textContent = "Próximo →";
                  }
                }

                function startTour() {
                  if (tourActive) return;
                  tourActive = true;
                  document.body.classList.add("tour-active");
                  setTourLockedSections(true);
                  document.getElementById("tour-banner").classList.add("visible");
                  // Padding generoso para o banner não cobrir os nós do topo (n3, n7, n9)
                  cy.fit(undefined, 130);
                  tourGoTo(0);
                }

                function endTour() {
                  tourActive = false;
                  tourStep = -1;
                  document.body.classList.remove("tour-active");
                  setTourLockedSections(false);
                  document.getElementById("tour-banner").classList.remove("visible");
                  cy.fit(undefined, 40);
                  const tourBtn = document.getElementById("tour-btn");
                  if (tourBtn) tourBtn.textContent = "↻ Refazer tour";
                }

                function tourNext() {
                  if (!tourActive) return;
                  if (tourStep === TOUR_BEATS.length - 1) endTour();
                  else tourGoTo(tourStep + 1);
                }
                function tourPrev() {
                  if (!tourActive) return;
                  tourGoTo(tourStep - 1);
                }

                document.getElementById("tour-btn").addEventListener("click", startTour);
                document.getElementById("tour-prev").addEventListener("click", tourPrev);
                document.getElementById("tour-next").addEventListener("click", tourNext);
                document.getElementById("tour-skip").addEventListener("click", () => {
                  endTour();
                  sirPause();
                });

                // Atalhos de teclado durante o tour: → / Enter avança, ← retrocede, Esc encerra
                document.addEventListener("keydown", e => {
                  if (!tourActive) return;
                  if (e.target && (e.target.tagName === "INPUT" || e.target.tagName === "TEXTAREA")) return;
                  if (e.key === "ArrowRight" || e.key === "Enter") {
                    e.preventDefault(); tourNext();
                  } else if (e.key === "ArrowLeft") {
                    e.preventDefault(); tourPrev();
                  } else if (e.key === "Escape") {
                    e.preventDefault(); endTour(); sirPause();
                  }
                });

                applyMetric("icdc");
                cy.fit(undefined, 40);
              </script>
            </body>
            </html>
            """;
}
