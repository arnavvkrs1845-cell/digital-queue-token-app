package com.queueapp.web;

import com.queueapp.db.DatabaseManager;
import com.queueapp.exception.CounterUnavailableException;
import com.queueapp.exception.InvalidTokenException;
import com.queueapp.exception.QueueEmptyException;
import com.queueapp.model.*;
import com.queueapp.service.CounterManager;
import com.queueapp.service.QueueManager;
import com.queueapp.service.ServiceCounter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Enterprise Multi-Terminal Web Server & REST API.
 * Hosts Self-Service Kiosk, Public TV Announcement Board (with Speech Synthesis),
 * Teller Desk Workstation, and Executive SLA & CSAT Analytics.
 */
public class WebServer {
    private final int port;
    private final QueueManager queueManager;
    private final CounterManager counterManager;
    private HttpServer server;

    public WebServer(int port, QueueManager queueManager, CounterManager counterManager) {
        this.port = port;
        this.queueManager = queueManager;
        this.counterManager = counterManager;
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/", new StaticPageHandler());
        server.createContext("/api/status", new StatusHandler());
        server.createContext("/api/issue", new IssueTokenHandler());
        server.createContext("/api/serve", new ServeTokenHandler());
        server.createContext("/api/cancel", new CancelTokenHandler());
        server.createContext("/api/ewt", new EwtHandler());
        server.createContext("/api/feedback", new FeedbackHandler());
        server.createContext("/api/aging/tick", new AgingTickHandler());
        server.createContext("/api/populate", new PopulateHandler());
        server.createContext("/api/simulation/toggle", new SimulationToggleHandler());
        server.createContext("/api/database/status", new DatabaseStatusHandler());
        server.createContext("/api/database/sync", new DatabaseSyncHandler());

        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
        System.out.println("🌐 High-End Digital Queue Hub launched at: http://localhost:" + port);
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    // --- Handlers ---

    private class StaticPageHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }
            String html;
            java.nio.file.Path webPath = java.nio.file.Path.of("web/index.html");
            if (java.nio.file.Files.exists(webPath)) {
                html = java.nio.file.Files.readString(webPath, StandardCharsets.UTF_8);
            } else {
                html = getIndexHtml();
            }
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    private class StatusHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            List<Token> waiting = queueManager.getWaitingTokensSnapshot();
            Collection<ServiceCounter> counters = counterManager.getAllCounters();

            double sumServiceMinutes = 0;
            for (Token t : waiting) {
                sumServiceMinutes += t.getEstimatedServiceMinutes();
            }
            double avgWaitTime = waiting.isEmpty() ? 5.0 : (sumServiceMinutes / waiting.size());
            int totalTokens = waiting.size();
            int totalCounters = Math.max(1, counters.size());
            int queueFormulaEwt = (int) Math.round((totalTokens * avgWaitTime) / totalCounters);

            StringBuilder json = new StringBuilder();
            json.append("{");
            json.append("\"simulationRunning\":").append(counterManager.isSimulationRunning()).append(",");
            json.append("\"waitingCount\":").append(waiting.size()).append(",");
            json.append("\"slaBreachedCount\":").append(queueManager.getSlaBreachedCount()).append(",");
            json.append("\"activeCounters\":").append(counters.size()).append(",");

            // Formula details: Total Tokens * Avg Wait Time / Total Counters
            json.append("\"ewtFormula\":{")
                    .append("\"expression\":\"Total Tokens * Avg Wait Time / Total Counters\",")
                    .append("\"totalTokens\":").append(totalTokens).append(",")
                    .append("\"avgWaitTime\":").append(String.format(Locale.US, "%.1f", avgWaitTime)).append(",")
                    .append("\"totalCounters\":").append(totalCounters).append(",")
                    .append("\"estimatedWaitMinutes\":").append(queueFormulaEwt)
                    .append("},");

            // Waiting tokens
            json.append("\"waitingTokens\":[");
            for (int i = 0; i < waiting.size(); i++) {
                Token t = waiting.get(i);
                if (i > 0) json.append(",");
                int tokenEwt = 0;
                try {
                    tokenEwt = queueManager.calculateEstimatedWaitTime(t.getFormattedTokenId());
                } catch (Exception ignored) {}
                json.append("{")
                        .append("\"id\":\"").append(escapeJson(t.getFormattedTokenId())).append("\",")
                        .append("\"name\":\"").append(escapeJson(t.getCustomer().getName())).append("\",")
                        .append("\"priority\":\"").append(escapeJson(t.getCustomer().getPriorityLevel().name())).append("\",")
                        .append("\"priorityLabel\":\"").append(escapeJson(t.getCustomer().getPriorityLevel().getDisplayName())).append("\",")
                        .append("\"service\":\"").append(escapeJson(t.getServiceType().getServiceName())).append("\",")
                        .append("\"time\":\"").append(t.getFormattedIssueTime()).append("\",")
                        .append("\"estMinutes\":").append(t.getEstimatedServiceMinutes()).append(",")
                        .append("\"elapsedMinutes\":").append(t.getActualElapsedWaitMinutes()).append(",")
                        .append("\"effectiveScore\":").append(String.format(Locale.US, "%.2f", t.getEffectivePriorityScore())).append(",")
                        .append("\"isSlaBreached\":").append(t.isSlaBreached()).append(",")
                        .append("\"tokenEwt\":").append(tokenEwt).append(",")
                        .append("\"status\":\"").append(t.getStatus().name()).append("\"")
                        .append("}");
            }
            json.append("],");

            // Counters
            json.append("\"counters\":[");
            int cIndex = 0;
            for (ServiceCounter c : counters) {
                if (cIndex > 0) json.append(",");
                Token cur = c.getCurrentServingToken();
                json.append("{")
                        .append("\"id\":").append(c.getCounterId()).append(",")
                        .append("\"name\":\"").append(escapeJson(c.getCounterName())).append("\",")
                        .append("\"specialization\":\"").append(escapeJson(c.getSpecialization().getDisplayName())).append("\",")
                        .append("\"isBusy\":").append(c.isBusy()).append(",")
                        .append("\"servedCount\":").append(c.getServedCount()).append(",")
                        .append("\"avgHandlingTime\":").append(String.format(Locale.US, "%.1f", c.getAverageHandlingTimeMinutes())).append(",")
                        .append("\"avgCsat\":").append(String.format(Locale.US, "%.1f", c.getAverageCsat())).append(",");
                if (cur != null) {
                    json.append("\"serving\":{")
                            .append("\"id\":\"").append(escapeJson(cur.getFormattedTokenId())).append("\",")
                            .append("\"name\":\"").append(escapeJson(cur.getCustomer().getName())).append("\",")
                            .append("\"service\":\"").append(escapeJson(cur.getServiceType().getServiceName())).append("\",")
                            .append("\"priority\":\"").append(escapeJson(cur.getCustomer().getPriorityLevel().name())).append("\"")
                            .append("}");
                } else {
                    json.append("\"serving\":null");
                }
                json.append("}");
                cIndex++;
            }
            json.append("]");
            json.append("}");

            sendJsonResponse(exchange, 200, json.toString());
        }
    }

    private class IssueTokenHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }

            Map<String, String> params = parseQueryParams(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String name = params.getOrDefault("name", "Customer").trim();
            String priorityType = params.getOrDefault("priority", params.getOrDefault("category", "REGULAR")).trim().toUpperCase();
            String serviceStr = params.getOrDefault("service", "QUICK_CASH").trim().toUpperCase();

            ServiceType serviceType;
            try {
                serviceType = ServiceType.valueOf(serviceStr);
            } catch (Exception e) {
                serviceType = ServiceType.QUICK_CASH;
            }

            Customer customer;
            String custId = "CUST-" + (int) (Math.random() * 9000 + 1000);
            try {
                if ("VIP".equalsIgnoreCase(priorityType)) {
                    String tier = params.getOrDefault("tier", "Platinum");
                    customer = new VIPCustomer(custId, name, tier);
                } else if ("SENIOR".equalsIgnoreCase(priorityType)) {
                    int age = Integer.parseInt(params.getOrDefault("age", "65"));
                    customer = new SeniorCustomer(custId, name, age);
                } else {
                    customer = new RegularCustomer(custId, name);
                }
            } catch (Exception e) {
                customer = new RegularCustomer(custId, name);
            }

            Token token = queueManager.issueToken(customer, serviceType);
            int ewt = 0;
            try {
                ewt = queueManager.calculateEstimatedWaitTime(token.getFormattedTokenId());
            } catch (Exception ignored) {}

            String json = String.format(Locale.US, "{\"success\":true,\"tokenId\":\"%s\",\"customerName\":\"%s\",\"priority\":\"%s\",\"service\":\"%s\",\"estWait\":%d,\"estDuration\":%d}",
                    token.getFormattedTokenId(), escapeJson(customer.getName()), customer.getPriorityLevel().name(), escapeJson(serviceType.getServiceName()), ewt, token.getEstimatedServiceMinutes());

            sendJsonResponse(exchange, 200, json);
        }
    }

    private class ServeTokenHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }

            Map<String, String> params = parseQueryParams(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int counterId = 1;
            try {
                counterId = Integer.parseInt(params.getOrDefault("counterId", "1"));
            } catch (Exception ignored) {}

            try {
                ServiceCounter counter = counterManager.getCounter(counterId);
                Token served = counter.serveNextManual();
                String json = String.format("{\"success\":true,\"tokenId\":\"%s\",\"customer\":\"%s\",\"counterId\":%d,\"counterName\":\"%s\",\"specialization\":\"%s\"}",
                        served.getFormattedTokenId(), escapeJson(served.getCustomer().getName()), counter.getCounterId(), escapeJson(counter.getCounterName()), escapeJson(counter.getSpecialization().getDisplayName()));
                sendJsonResponse(exchange, 200, json);
            } catch (QueueEmptyException | CounterUnavailableException e) {
                sendJsonResponse(exchange, 400, "{\"success\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
            }
        }
    }

    private class CancelTokenHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }
            Map<String, String> params = parseQueryParams(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String tokenId = params.getOrDefault("tokenId", "");

            try {
                Token cancelled = queueManager.cancelToken(tokenId);
                sendJsonResponse(exchange, 200, "{\"success\":true,\"tokenId\":\"" + cancelled.getFormattedTokenId() + "\"}");
            } catch (InvalidTokenException e) {
                sendJsonResponse(exchange, 400, "{\"success\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
            }
        }
    }

    private class EwtHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String query = exchange.getRequestURI().getQuery();
            Map<String, String> params = parseQueryParams(query);
            String tokenId = params.getOrDefault("tokenId", "");

            try {
                int ewt = queueManager.calculateEstimatedWaitTime(tokenId);
                sendJsonResponse(exchange, 200, "{\"success\":true,\"tokenId\":\"" + escapeJson(tokenId) + "\",\"ewt\":" + ewt + "}");
            } catch (InvalidTokenException e) {
                sendJsonResponse(exchange, 400, "{\"success\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
            }
        }
    }

    private class FeedbackHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }
            Map<String, String> params = parseQueryParams(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String tokenId = params.getOrDefault("tokenId", "");
            int rating = 5;
            try {
                rating = Integer.parseInt(params.getOrDefault("rating", "5"));
            } catch (Exception ignored) {}
            String comments = params.getOrDefault("comments", "Excellent service");

            Token token = queueManager.findTokenById(tokenId);
            if (token == null) {
                sendJsonResponse(exchange, 404, "{\"success\":false,\"error\":\"Token not found: " + escapeJson(tokenId) + "\"}");
                return;
            }
            CustomerFeedback fb;
            try {
                fb = new CustomerFeedback(rating, comments);
            } catch (IllegalArgumentException e) {
                sendJsonResponse(exchange, 400, "{\"success\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
                return;
            }
            token.setFeedback(fb);
            int counterId = (token.getAssignedCounterId() != null) ? token.getAssignedCounterId() : 1;
            if (token.getAssignedCounterId() != null) {
                try {
                    ServiceCounter sc = counterManager.getCounter(token.getAssignedCounterId());
                    sc.recordFeedback(fb);
                } catch (Exception ignored) {}
            }
            try {
                DatabaseManager.getInstance().saveFeedback(tokenId, fb, counterId, token.getCustomer().getName());
            } catch (Exception ignored) {}
            sendJsonResponse(exchange, 200, "{\"success\":true,\"message\":\"CSAT Feedback recorded successfully!\"}");
        }
    }

    private class AgingTickHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }
            Map<String, String> params = parseQueryParams(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int minutes = 5;
            try {
                minutes = Integer.parseInt(params.getOrDefault("minutes", "5"));
            } catch (Exception ignored) {}
            minutes = Math.max(1, Math.min(120, minutes));

            queueManager.applyAgingTick(minutes);
            sendJsonResponse(exchange, 200, "{\"success\":true,\"message\":\"Applied +" + minutes + " minutes anti-starvation aging tick!\"}");
        }
    }

    private class PopulateHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }

            queueManager.issueToken(new RegularCustomer("CUST-101", "David Miller"), ServiceType.QUICK_CASH);
            queueManager.issueToken(new RegularCustomer("CUST-102", "Sarah Connor"), ServiceType.LOAN_CONSULTATION);
            queueManager.issueToken(new SeniorCustomer("CUST-201", "Martha Stewart", 68), ServiceType.ACCOUNT_SERVICES);
            queueManager.issueToken(new VIPCustomer("CUST-301", "Elena Vance", "Platinum"), ServiceType.LOAN_CONSULTATION);
            queueManager.issueToken(new SeniorCustomer("CUST-202", "Arthur Pendelton", 72), ServiceType.GENERAL_INQUIRY);

            sendJsonResponse(exchange, 200, "{\"success\":true,\"message\":\"Realistic VIP, Senior & Regular tokens loaded!\"}");
        }
    }

    private class SimulationToggleHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }

            if (counterManager.isSimulationRunning()) {
                counterManager.stopSimulation();
            } else {
                if (queueManager.getWaitingCount() == 0) {
                    queueManager.issueToken(new RegularCustomer("CUST-101", "David Miller"), ServiceType.QUICK_CASH);
                    queueManager.issueToken(new SeniorCustomer("CUST-201", "Martha Stewart", 68), ServiceType.ACCOUNT_SERVICES);
                    queueManager.issueToken(new VIPCustomer("CUST-301", "Elena Vance", "Platinum"), ServiceType.LOAN_CONSULTATION);
                }
                counterManager.startSimulation();
            }

            sendJsonResponse(exchange, 200, "{\"success\":true,\"running\":" + counterManager.isSimulationRunning() + "}");
        }
    }

    private class DatabaseStatusHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }
            Map<String, Object> stats = DatabaseManager.getInstance().getDatabaseStatistics();
            StringBuilder json = new StringBuilder("{");
            int i = 0;
            for (Map.Entry<String, Object> entry : stats.entrySet()) {
                if (i++ > 0) json.append(",");
                json.append("\"").append(entry.getKey()).append("\":");
                if (entry.getValue() instanceof Boolean || entry.getValue() instanceof Number) {
                    json.append(entry.getValue());
                } else {
                    json.append("\"").append(escapeJson(String.valueOf(entry.getValue()))).append("\"");
                }
            }
            json.append("}");
            sendJsonResponse(exchange, 200, json.toString());
        }
    }

    private class DatabaseSyncHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }
            DatabaseManager.getInstance().syncAll(queueManager.getAllTokensSnapshot(), counterManager.getAllCounters());
            sendJsonResponse(exchange, 200, "{\"success\":true,\"message\":\"All queue, counter, and feedback data successfully synced to MySQL & database_inserts.sql!\"}");
        }
    }

    private static void sendJsonResponse(HttpExchange exchange, int statusCode, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void sendResponse(HttpExchange exchange, int statusCode, String message) throws IOException {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    private static Map<String, String> parseQueryParams(String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null || query.isEmpty()) return map;
        String[] pairs = query.split("&");
        for (String pair : pairs) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) {
                map.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8), URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
            } else if (kv.length == 1) {
                map.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8), "");
            }
        }
        return map;
    }

    private static String getIndexHtml() {
        return """
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>OmniQueue Pro | Enterprise Digital Queue & Token Hub</title>
    <link rel="preconnect" href="https://fonts.googleapis.com">
    <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
    <link href="https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@400;500;600;700;800&family=JetBrains+Mono:wght@500;700&display=swap" rel="stylesheet">
    <style>
        :root {
            --bg-canvas: #090d16;
            --bg-surface: #111827;
            --bg-card: rgba(17, 24, 39, 0.75);
            --border: rgba(255, 255, 255, 0.08);
            --border-active: #6366f1;
            --text-primary: #f8fafc;
            --text-secondary: #94a3b8;
            --primary: #4f46e5;
            --primary-glow: rgba(99, 102, 241, 0.35);
            --vip-gold: #f59e0b;
            --senior-cyan: #06b6d4;
            --regular-slate: #64748b;
            --success: #10b981;
            --danger: #ef4444;
            --font-mono: 'JetBrains Mono', monospace;
        }

        * { box-sizing: border-box; margin: 0; padding: 0; font-family: 'Plus Jakarta Sans', sans-serif; }
        body {
            background-color: var(--bg-canvas);
            color: var(--text-primary);
            min-height: 100vh;
            background-image: 
                radial-gradient(at 0% 0%, rgba(79, 70, 229, 0.18) 0px, transparent 45%),
                radial-gradient(at 100% 100%, rgba(16, 185, 129, 0.12) 0px, transparent 45%);
            background-attachment: fixed;
            display: flex;
            flex-direction: column;
        }

        /* Top Navigation Bar */
        .navbar {
            background: rgba(17, 24, 39, 0.85);
            backdrop-filter: blur(20px);
            border-bottom: 1px solid var(--border);
            padding: 14px 28px;
            display: flex;
            justify-content: space-between;
            align-items: center;
            position: sticky;
            top: 0;
            z-index: 50;
        }

        .brand {
            display: flex;
            align-items: center;
            gap: 12px;
        }

        .brand-badge {
            width: 38px;
            height: 38px;
            background: linear-gradient(135deg, #6366f1, #a855f7);
            border-radius: 10px;
            display: flex;
            align-items: center;
            justify-content: center;
            font-size: 20px;
            box-shadow: 0 4px 14px var(--primary-glow);
        }

        .brand-title {
            font-size: 1.15rem;
            font-weight: 800;
            letter-spacing: -0.02em;
        }

        .brand-sub {
            font-size: 0.75rem;
            color: var(--text-secondary);
        }

        .nav-tabs {
            display: flex;
            gap: 6px;
            background: #0b1120;
            padding: 5px;
            border-radius: 12px;
            border: 1px solid var(--border);
        }

        .nav-tab {
            padding: 8px 16px;
            border-radius: 8px;
            font-size: 0.825rem;
            font-weight: 600;
            color: var(--text-secondary);
            border: none;
            background: transparent;
            cursor: pointer;
            transition: all 0.2s ease;
            display: flex;
            align-items: center;
            gap: 8px;
        }

        .nav-tab.active {
            background: var(--primary);
            color: #fff;
            box-shadow: 0 2px 10px var(--primary-glow);
        }

        .nav-tab:hover:not(.active) {
            color: #fff;
            background: rgba(255, 255, 255, 0.04);
        }

        /* Views Container */
        .view-content {
            padding: 28px;
            max-width: 1440px;
            margin: 0 auto;
            width: 100%;
            flex: 1;
        }

        .tab-panel {
            display: none;
            animation: fadeIn 0.3s ease;
        }

        .tab-panel.active {
            display: block;
        }

        @keyframes fadeIn {
            from { opacity: 0; transform: translateY(6px); }
            to { opacity: 1; transform: translateY(0); }
        }

        /* Buttons & UI Controls */
        .btn {
            background: rgba(255, 255, 255, 0.05);
            border: 1px solid var(--border);
            color: var(--text-primary);
            padding: 10px 18px;
            border-radius: 10px;
            font-weight: 600;
            font-size: 0.875rem;
            cursor: pointer;
            transition: all 0.2s ease;
            display: inline-flex;
            align-items: center;
            gap: 8px;
        }

        .btn:hover {
            border-color: rgba(99, 102, 241, 0.5);
            background: rgba(99, 102, 241, 0.1);
            transform: translateY(-1px);
        }

        .btn-primary {
            background: linear-gradient(135deg, #4f46e5, #7c3aed);
            border: none;
            box-shadow: 0 4px 14px var(--primary-glow);
        }

        .btn-primary:hover {
            opacity: 0.95;
            box-shadow: 0 6px 20px var(--primary-glow);
        }

        .btn-success {
            background: linear-gradient(135deg, #10b981, #059669);
            border: none;
        }

        .card {
            background: var(--bg-card);
            backdrop-filter: blur(16px);
            border: 1px solid var(--border);
            border-radius: 18px;
            padding: 24px;
            box-shadow: 0 8px 30px rgba(0, 0, 0, 0.3);
        }

        .card-header {
            display: flex;
            justify-content: space-between;
            align-items: center;
            margin-bottom: 20px;
        }

        .card-title {
            font-size: 1.15rem;
            font-weight: 700;
            display: flex;
            align-items: center;
            gap: 10px;
        }

        /* Kiosk Styles */
        .kiosk-container {
            display: grid;
            grid-template-columns: 1fr 420px;
            gap: 28px;
        }

        @media (max-width: 960px) {
            .kiosk-container { grid-template-columns: 1fr; }
        }

        .kiosk-categories {
            display: grid;
            grid-template-columns: repeat(3, 1fr);
            gap: 14px;
            margin-bottom: 20px;
        }

        .category-card {
            background: rgba(255, 255, 255, 0.02);
            border: 2px solid var(--border);
            border-radius: 14px;
            padding: 16px;
            text-align: center;
            cursor: pointer;
            transition: all 0.2s ease;
        }

        .category-card.selected {
            border-color: var(--primary);
            background: rgba(99, 102, 241, 0.12);
        }

        .ticket-receipt-card {
            background: #fff;
            color: #0f172a;
            border-radius: 16px;
            padding: 24px;
            box-shadow: 0 12px 40px rgba(0, 0, 0, 0.5);
            position: relative;
            overflow: hidden;
            border-top: 6px solid #4f46e5;
        }

        .ticket-token-huge {
            font-family: var(--font-mono);
            font-size: 2.5rem;
            font-weight: 800;
            color: #1e1b4b;
            text-align: center;
            margin: 12px 0;
            letter-spacing: 0.05em;
        }

        /* Public TV Board */
        .tv-board-grid {
            display: grid;
            grid-template-columns: 1fr 400px;
            gap: 24px;
        }

        .now-calling-card {
            background: linear-gradient(135deg, #1e1b4b, #0f172a);
            border: 2px solid #6366f1;
            border-radius: 20px;
            padding: 32px;
            text-align: center;
            box-shadow: 0 0 50px rgba(99, 102, 241, 0.25);
            margin-bottom: 24px;
        }

        .tv-token-display {
            font-family: var(--font-mono);
            font-size: 4rem;
            font-weight: 800;
            color: #38bdf8;
            letter-spacing: 0.08em;
            margin: 16px 0;
            text-shadow: 0 0 25px rgba(56, 189, 248, 0.6);
        }

        /* Teller Terminal */
        .teller-grid {
            display: grid;
            grid-template-columns: 320px 1fr;
            gap: 24px;
        }

        .desk-selector-card {
            background: rgba(255, 255, 255, 0.02);
            border: 1px solid var(--border);
            border-radius: 14px;
            padding: 16px;
            margin-bottom: 12px;
            cursor: pointer;
            transition: all 0.2s;
        }

        .desk-selector-card.active {
            border-color: #6366f1;
            background: rgba(99, 102, 241, 0.15);
        }

        /* Table & Badges */
        table { width: 100%; border-collapse: collapse; text-align: left; }
        th { font-size: 0.75rem; text-transform: uppercase; letter-spacing: 0.05em; color: var(--text-secondary); padding: 12px 14px; border-bottom: 1px solid var(--border); }
        td { padding: 14px; font-size: 0.875rem; border-bottom: 1px solid rgba(255, 255, 255, 0.04); }
        tr:hover td { background: rgba(255, 255, 255, 0.02); }

        .badge {
            display: inline-block;
            padding: 4px 10px;
            border-radius: 9999px;
            font-size: 0.75rem;
            font-weight: 700;
        }

        .badge-vip { background: #b45309; color: #fef3c7; }
        .badge-senior { background: #0e7490; color: #cffafe; }
        .badge-regular { background: #334155; color: #cbd5e1; }
        .badge-breach { background: #dc2626; color: #fee2e2; animation: pulse 1.5s infinite; }

        @keyframes pulse { 0% { opacity: 1; } 50% { opacity: 0.5; } 100% { opacity: 1; } }

        /* Toast Announcement */
        .toast {
            position: fixed;
            bottom: 24px;
            right: 24px;
            background: #1e1b4b;
            border: 1px solid #6366f1;
            padding: 16px 22px;
            border-radius: 14px;
            box-shadow: 0 10px 30px rgba(0, 0, 0, 0.6);
            display: flex;
            align-items: center;
            gap: 12px;
            transform: translateY(150%);
            transition: transform 0.3s cubic-bezier(0.4, 0, 0.2, 1);
            z-index: 1000;
        }

        .toast.show { transform: translateY(0); }
    </style>
</head>
<body>

    <!-- Main Navigation Bar -->
    <nav class="navbar">
        <div class="brand">
            <div class="brand-badge">⚡</div>
            <div>
                <div class="brand-title">OmniQueue Pro</div>
                <div class="brand-sub">Java OOP Multi-Channel Smart Queue Platform</div>
            </div>
        </div>

        <div class="nav-tabs">
            <button class="nav-tab active" onclick="switchTab('kiosk')">📱 Self-Service Kiosk</button>
            <button class="nav-tab" onclick="switchTab('tv')">📺 Public TV Board</button>
            <button class="nav-tab" onclick="switchTab('teller')">💻 Teller Desk Terminal</button>
            <button class="nav-tab" onclick="switchTab('analytics')">📈 SLA & CSAT Analytics</button>
        </div>

        <div style="display:flex; gap:10px;">
            <button class="btn" onclick="populateDemoData()">🧪 Seed Data</button>
            <button class="btn btn-success" id="simToggleBtn" onclick="toggleSimulation()">🤖 Auto-Simulate</button>
        </div>
    </nav>

    <!-- Main Container -->
    <div class="view-content">

        <!-- TAB 1: SELF-SERVICE KIOSK -->
        <div id="tab-kiosk" class="tab-panel active">
            <div class="kiosk-container">
                <div class="card">
                    <div class="card-header">
                        <div class="card-title">🎟️ Welcome! Please Take a Token</div>
                        <div style="font-size:0.825rem; color:var(--text-secondary);">Touch Screen Self-Service Kiosk</div>
                    </div>
                    <form onsubmit="handleKioskSubmit(event)">
                        <div style="margin-bottom: 18px;">
                            <label style="display:block; font-size:0.8rem; font-weight:700; color:var(--text-secondary); margin-bottom:8px; text-transform:uppercase;">1. Enter Your Full Name</label>
                            <input type="text" id="kioskName" placeholder="e.g. Alex Morgan" required style="width:100%; background:#0b1120; border:1px solid var(--border); color:#fff; padding:14px; border-radius:10px; font-size:1rem;">
                        </div>

                        <div style="margin-bottom: 18px;">
                            <label style="display:block; font-size:0.8rem; font-weight:700; color:var(--text-secondary); margin-bottom:8px; text-transform:uppercase;">2. Select Customer Category</label>
                            <div class="kiosk-categories">
                                <div class="category-card selected" id="cat-reg" onclick="selectKioskCategory('REGULAR')">
                                    <div style="font-size:24px; margin-bottom:6px;">👤</div>
                                    <div style="font-weight:700; font-size:0.9rem;">Regular</div>
                                    <div style="font-size:0.75rem; color:var(--text-secondary);">General Queue</div>
                                </div>
                                <div class="category-card" id="cat-snr" onclick="selectKioskCategory('SENIOR')">
                                    <div style="font-size:24px; margin-bottom:6px;">👵</div>
                                    <div style="font-weight:700; font-size:0.9rem;">Senior Citizen</div>
                                    <div style="font-size:0.75rem; color:var(--text-secondary);">Priority Desk (60+)</div>
                                </div>
                                <div class="category-card" id="cat-vip" onclick="selectKioskCategory('VIP')">
                                    <div style="font-size:24px; margin-bottom:6px;">👑</div>
                                    <div style="font-weight:700; font-size:0.9rem;">VIP Executive</div>
                                    <div style="font-size:0.75rem; color:var(--text-secondary);">Fast-Track Access</div>
                                </div>
                            </div>
                        </div>

                        <div id="kioskSeniorBox" style="display:none; margin-bottom:18px;">
                            <label style="display:block; font-size:0.8rem; font-weight:700; color:var(--text-secondary); margin-bottom:8px;">Senior Age (Must be 60+)</label>
                            <input type="number" id="kioskAge" value="68" min="60" style="width:100%; background:#0b1120; border:1px solid var(--border); color:#fff; padding:12px; border-radius:10px;">
                        </div>

                        <div style="margin-bottom: 22px;">
                            <label style="display:block; font-size:0.8rem; font-weight:700; color:var(--text-secondary); margin-bottom:8px; text-transform:uppercase;">3. Select Requested Service</label>
                            <select id="kioskService" style="width:100%; background:#0b1120; border:1px solid var(--border); color:#fff; padding:14px; border-radius:10px; font-size:0.95rem;">
                                <option value="QUICK_CASH">⚡ Quick Cash / Deposit (~3 mins)</option>
                                <option value="ACCOUNT_SERVICES">📝 Account Opening & Updates (~8 mins)</option>
                                <option value="LOAN_CONSULTATION">💼 Loan & Wealth Advisory (~15 mins)</option>
                                <option value="GENERAL_INQUIRY">ℹ️ General Inquiry & Support (~5 mins)</option>
                            </select>
                        </div>

                        <button type="submit" class="btn btn-primary" style="width:100%; justify-content:center; padding:16px; font-size:1.05rem;">
                            🖨️ Print & Issue Token
                        </button>
                    </form>
                </div>

                <!-- Digital Ticket Pass -->
                <div>
                    <div class="card-title" style="margin-bottom:14px;">🎫 Digital Boarding Ticket Pass</div>
                    <div class="ticket-receipt-card" id="ticketPassView">
                        <div style="text-align:center; font-size:0.75rem; font-weight:800; letter-spacing:0.1em; color:#6366f1; text-transform:uppercase;">OMNIQUEUE DIGITAL PASS</div>
                        <div class="ticket-token-huge" id="passTokenId">REG-100</div>
                        <div style="text-align:center; font-size:0.9rem; font-weight:700; color:#334155; margin-bottom:14px;" id="passCustomerName">Guest Customer</div>
                        <hr style="border:none; border-top:1px dashed #cbd5e1; margin: 14px 0;">
                        <div style="display:flex; justify-content:space-between; font-size:0.825rem; margin-bottom:8px;">
                            <span style="color:#64748b;">Service:</span>
                            <strong id="passService">Quick Cash</strong>
                        </div>
                        <div style="display:flex; justify-content:space-between; font-size:0.825rem; margin-bottom:8px;">
                            <span style="color:#64748b;">Priority Tier:</span>
                            <strong id="passPriority">Regular Priority</strong>
                        </div>
                        <div style="display:flex; justify-content:space-between; font-size:0.825rem; margin-bottom:8px;">
                            <span style="color:#64748b;">Est. Wait Time:</span>
                            <strong style="color:#4f46e5;" id="passWait">~0 mins</strong>
                        </div>
                        <div style="text-align:center; margin-top:16px; padding:10px; background:#f1f5f9; border-radius:10px; font-size:0.75rem; color:#475569;">
                            📲 Scan or show this token when your number is called on the display board.
                        </div>
                    </div>
                </div>
            </div>
        </div>

        <!-- TAB 2: PUBLIC HIGH-VIS TV ANNOUNCEMENT BOARD -->
        <div id="tab-tv" class="tab-panel">
            <div class="tv-board-grid">
                <div>
                    <div class="now-calling-card">
                        <div style="font-size:1.1rem; font-weight:700; letter-spacing:0.1em; color:#818cf8; text-transform:uppercase;">🔔 ATTENTION PLEASE • NOW SERVING</div>
                        <div class="tv-token-display" id="tvHeroToken">--</div>
                        <div style="font-size:1.4rem; font-weight:700; color:#fff;" id="tvHeroCustomer">Waiting for Next Call...</div>
                        <div style="font-size:1rem; color:#38bdf8; margin-top:6px;" id="tvHeroCounter">--</div>
                    </div>

                    <div class="card">
                        <div class="card-title">🏢 Active Desk Statuses</div>
                        <div style="display:grid; grid-template-columns: repeat(3, 1fr); gap:16px; margin-top:16px;" id="tvCountersGrid">
                            <!-- Populated via JS -->
                        </div>
                    </div>
                </div>

                <div>
                    <div class="card">
                        <div class="card-header">
                            <div class="card-title">📋 Upcoming in Queue</div>
                            <span class="badge" id="tvWaitBadge" style="background:#312e81; color:#c7d2fe;">0 Waiting</span>
                        </div>
                        <div style="max-height: 480px; overflow-y:auto;" id="tvUpcomingList">
                            <!-- Populated via JS -->
                        </div>
                    </div>
                </div>
            </div>
        </div>

        <!-- TAB 3: TELLER DESK TERMINAL -->
        <div id="tab-teller" class="tab-panel">
            <div class="teller-grid">
                <div>
                    <div class="card-title" style="margin-bottom:14px;">👤 Select Active Desk</div>
                    <div id="tellerDeskList">
                        <!-- Desks -->
                    </div>
                </div>

                <div>
                    <div class="card" id="tellerActiveDeskCard">
                        <div class="card-header">
                            <div>
                                <div class="card-title" id="tellerDeskTitle">Desk #1: Express Fast-Track</div>
                                <div style="font-size:0.8rem; color:#818cf8;" id="tellerDeskSpec">Specialization: Quick Cash</div>
                            </div>
                            <div class="badge" id="tellerDeskStatusBadge" style="background:#10b981; color:#fff;">READY</div>
                        </div>

                        <div style="background:rgba(255,255,255,0.02); border:1px solid var(--border); border-radius:14px; padding:24px; text-align:center; margin-bottom:20px;">
                            <div style="font-size:0.8rem; color:var(--text-secondary); text-transform:uppercase;">Currently Serving Customer</div>
                            <div style="font-family:var(--font-mono); font-size:2.8rem; font-weight:800; color:#38bdf8; margin:10px 0;" id="tellerServingToken">--</div>
                            <div style="font-size:1.1rem; font-weight:600;" id="tellerServingName">No active customer</div>
                            <div style="font-size:0.85rem; color:var(--text-secondary);" id="tellerServingService">--</div>
                        </div>

                        <div style="display:flex; gap:14px;">
                            <button class="btn btn-primary" style="flex:1; justify-content:center; padding:14px;" onclick="tellerCallNext()">
                                ⚡ Call Next Priority Token
                            </button>
                            <button class="btn btn-success" style="padding:14px 20px;" onclick="openCsatModal()">
                                ⭐ Complete & Rate CSAT
                            </button>
                        </div>
                    </div>
                </div>
            </div>
        </div>

        <!-- TAB 4: SLA & CSAT ANALYTICS -->
        <div id="tab-analytics" class="tab-panel">
            <div style="display:grid; grid-template-columns: repeat(4, 1fr); gap:16px; margin-bottom:24px;">
                <div class="card">
                    <div style="font-size:0.8rem; color:var(--text-secondary);">TOTAL WAITING</div>
                    <div style="font-size:2rem; font-weight:800; color:#fff; margin-top:6px;" id="statWaiting">0</div>
                </div>
                <div class="card">
                    <div style="font-size:0.8rem; color:var(--text-secondary);">SLA BREACHES RISK</div>
                    <div style="font-size:2rem; font-weight:800; color:#ef4444; margin-top:6px;" id="statBreaches">0</div>
                </div>
                <div class="card">
                    <div style="font-size:0.8rem; color:var(--text-secondary);">ACTIVE DESKS</div>
                    <div style="font-size:2rem; font-weight:800; color:#10b981; margin-top:6px;" id="statDesks">3</div>
                </div>
                <div class="card">
                    <div style="font-size:0.8rem; color:var(--text-secondary);">ANTI-STARVATION AGING</div>
                    <button class="btn" style="margin-top:8px; font-size:0.75rem; width:100%; justify-content:center;" onclick="applyAgingTick(5)">
                        ⏩ Advance +5 Mins Aging
                    </button>
                </div>
            </div>

            <div class="card">
                <div class="card-header">
                    <div class="card-title">📊 Live Queue Priority Hierarchy (Effective Priority Score Matrix)</div>
                    <div style="font-size:0.8rem; color:var(--text-secondary);">Dynamic Anti-Starvation Decay in Action</div>
                </div>
                <div style="overflow-x:auto;">
                    <table>
                        <thead>
                            <tr>
                                <th>Rank</th>
                                <th>Token ID</th>
                                <th>Customer</th>
                                <th>Base Tier</th>
                                <th>Elapsed Wait</th>
                                <th>Effective Dynamic Score</th>
                                <th>SLA Status</th>
                                <th>Service</th>
                                <th>Action</th>
                            </tr>
                        </thead>
                        <tbody id="analyticsTableBody">
                            <!-- Table -->
                        </tbody>
                    </table>
                </div>
            </div>
        </div>

    </div>

    <!-- CSAT Feedback Survey Modal -->
    <div id="csatModal" style="display:none; position:fixed; inset:0; background:rgba(0,0,0,0.7); backdrop-filter:blur(8px); z-index:2000; align-items:center; justify-content:center;">
        <div class="card" style="width:400px; background:#1e1b4b; border:1px solid #6366f1;">
            <div class="card-title" style="margin-bottom:12px;">⭐ Customer Satisfaction (CSAT)</div>
            <p style="font-size:0.85rem; color:var(--text-secondary); margin-bottom:16px;">How was the customer's experience at the counter today?</p>
            <div style="display:flex; justify-content:center; gap:10px; margin-bottom:18px;">
                <button class="btn" onclick="submitCsat(5)">⭐⭐⭐⭐⭐ (5)</button>
                <button class="btn" onclick="submitCsat(4)">⭐⭐⭐⭐ (4)</button>
                <button class="btn" onclick="submitCsat(3)">⭐⭐⭐ (3)</button>
            </div>
            <button class="btn" style="width:100%; justify-content:center;" onclick="closeCsatModal()">Skip / Close</button>
        </div>
    </div>

    <!-- Announcement Toast -->
    <div id="toast" class="toast">
        <span style="font-size:24px;">🔔</span>
        <div>
            <div style="font-weight:700;" id="toastTitle">Now Calling</div>
            <div style="font-size:0.85rem; color:#c7d2fe;" id="toastBody">Token at Counter</div>
        </div>
    </div>

    <script>
        let selectedCategory = 'REGULAR';
        let selectedTellerDeskId = 1;
        let lastAnnouncedTokenId = null;
        let latestData = null;

        function switchTab(tabId) {
            document.querySelectorAll('.nav-tab').forEach(b => b.classList.remove('active'));
            document.querySelectorAll('.tab-panel').forEach(p => p.classList.remove('active'));

            const tabBtn = Array.from(document.querySelectorAll('.nav-tab')).find(b => b.getAttribute('onclick').includes(tabId));
            if (tabBtn) tabBtn.classList.add('active');

            const panel = document.getElementById(`tab-${tabId}`);
            if (panel) panel.classList.add('active');
        }

        function selectKioskCategory(cat) {
            selectedCategory = cat;
            document.querySelectorAll('.category-card').forEach(c => c.classList.remove('selected'));
            document.getElementById(`cat-${cat.toLowerCase().substring(0,3)}`).classList.add('selected');
            document.getElementById('kioskSeniorBox').style.display = (cat === 'SENIOR') ? 'block' : 'none';
        }

        async function fetchStatus() {
            try {
                const res = await fetch('/api/status');
                latestData = await res.json();
                renderAll(latestData);
            } catch (e) {
                console.error("Poll error:", e);
            }
        }

        function renderAll(data) {
            // Update Sim button
            const simBtn = document.getElementById('simToggleBtn');
            if (data.simulationRunning) {
                simBtn.className = "btn btn-primary";
                simBtn.innerHTML = "🛑 Stop Simulation";
            } else {
                simBtn.className = "btn btn-success";
                simBtn.innerHTML = "🤖 Auto-Simulate";
            }

            // TV Hero Announcement
            let activeServing = data.counters.find(c => c.serving);
            if (activeServing && activeServing.serving.id !== lastAnnouncedTokenId) {
                lastAnnouncedTokenId = activeServing.serving.id;
                document.getElementById('tvHeroToken').textContent = activeServing.serving.id;
                document.getElementById('tvHeroCustomer').textContent = `${activeServing.serving.name} (${activeServing.serving.service})`;
                document.getElementById('tvHeroCounter').textContent = `Proceed to ${activeServing.name} (${activeServing.specialization})`;
                
                // Voice Call Audio Synthesizer!
                speakAnnouncement(activeServing.serving.id, activeServing.id);
            }

            // TV Counters Grid
            document.getElementById('tvCountersGrid').innerHTML = data.counters.map(c => `
                <div style="background:rgba(255,255,255,0.03); border:1px solid ${c.isBusy ? '#f59e0b' : '#10b981'}; border-radius:12px; padding:14px; text-align:center;">
                    <div style="font-weight:700; font-size:0.9rem;">${c.name}</div>
                    <div style="font-size:0.75rem; color:var(--text-secondary); margin-bottom:8px;">${c.specialization}</div>
                    <div style="font-family:var(--font-mono); font-size:1.4rem; font-weight:800; color:${c.isBusy ? '#38bdf8' : '#10b981'};">
                        ${c.serving ? c.serving.id : 'IDLE'}
                    </div>
                </div>
            `).join('');

            // TV Upcoming list
            document.getElementById('tvWaitBadge').textContent = `${data.waitingCount} Waiting`;
            document.getElementById('tvUpcomingList').innerHTML = (data.waitingTokens.length === 0) 
                ? `<div style="text-align:center; padding:30px; color:var(--text-secondary);">No customers in queue.</div>`
                : data.waitingTokens.slice(0, 8).map((t, idx) => `
                    <div style="display:flex; justify-content:space-between; align-items:center; padding:10px 12px; border-bottom:1px solid rgba(255,255,255,0.04);">
                        <span style="font-weight:700; color:#818cf8; width:30px;">#${idx+1}</span>
                        <span style="font-family:var(--font-mono); font-weight:700; color:#38bdf8;">${t.id}</span>
                        <span>${t.name}</span>
                        <span class="badge badge-${t.priority.toLowerCase()}">${t.priorityLabel}</span>
                    </div>
                `).join('');

            // Teller Desks
            document.getElementById('tellerDeskList').innerHTML = data.counters.map(c => `
                <div class="desk-selector-card ${c.id === selectedTellerDeskId ? 'active' : ''}" onclick="selectTellerDesk(${c.id})">
                    <div style="display:flex; justify-content:space-between;">
                        <strong style="font-size:0.95rem;">${c.name}</strong>
                        <span style="font-size:0.75rem; color:${c.isBusy ? '#f59e0b' : '#10b981'}; font-weight:700;">${c.isBusy ? 'BUSY' : 'READY'}</span>
                    </div>
                    <div style="font-size:0.75rem; color:var(--text-secondary); margin-top:4px;">${c.specialization}</div>
                    <div style="font-size:0.75rem; color:var(--text-secondary); margin-top:6px;">CSAT: ⭐ ${c.avgCsat} | Served: ${c.servedCount}</div>
                </div>
            `).join('');

            // Teller Selected Desk Info
            const curDesk = data.counters.find(c => c.id === selectedTellerDeskId) || data.counters[0];
            if (curDesk) {
                document.getElementById('tellerDeskTitle').textContent = curDesk.name;
                document.getElementById('tellerDeskSpec').textContent = `Specialization: ${curDesk.specialization}`;
                document.getElementById('tellerDeskStatusBadge').textContent = curDesk.isBusy ? 'BUSY' : 'READY';
                document.getElementById('tellerDeskStatusBadge').style.background = curDesk.isBusy ? '#f59e0b' : '#10b981';

                if (curDesk.serving) {
                    document.getElementById('tellerServingToken').textContent = curDesk.serving.id;
                    document.getElementById('tellerServingName').textContent = curDesk.serving.name;
                    document.getElementById('tellerServingService').textContent = curDesk.serving.service;
                } else {
                    document.getElementById('tellerServingToken').textContent = '--';
                    document.getElementById('tellerServingName').textContent = 'No active customer';
                    document.getElementById('tellerServingService').textContent = 'Click [Call Next] to pull from queue';
                }
            }

            // Analytics Panel
            document.getElementById('statWaiting').textContent = data.waitingCount;
            document.getElementById('statBreaches').textContent = data.slaBreachedCount;
            document.getElementById('statDesks').textContent = data.activeCounters;

            document.getElementById('analyticsTableBody').innerHTML = (data.waitingTokens.length === 0)
                ? `<tr><td colspan="9" style="text-align:center; padding:24px; color:var(--text-secondary);">Queue is completely clear.</td></tr>`
                : data.waitingTokens.map((t, idx) => `
                    <tr>
                        <td style="font-weight:700; color:#818cf8;">#${idx+1}</td>
                        <td style="font-family:var(--font-mono); font-weight:700; color:#38bdf8;">${t.id}</td>
                        <td>${t.name}</td>
                        <td><span class="badge badge-${t.priority.toLowerCase()}">${t.priorityLabel}</span></td>
                        <td>${t.elapsedMinutes} mins</td>
                        <td style="font-weight:700; color:#a855f7;">${t.effectiveScore}</td>
                        <td>
                            ${t.isSlaBreached ? '<span class="badge badge-breach">⚠️ SLA Breach</span>' : '<span style="color:#10b981; font-size:0.75rem;">✓ In SLA</span>'}
                        </td>
                        <td>${t.service}</td>
                        <td>
                            <button class="btn" style="padding:3px 8px; font-size:0.7rem; color:#ef4444;" onclick="cancelToken('${t.id}')">Cancel</button>
                        </td>
                    </tr>
                `).join('');
        }

        function selectTellerDesk(id) {
            selectedTellerDeskId = id;
            if (latestData) renderAll(latestData);
        }

        async function handleKioskSubmit(e) {
            e.preventDefault();
            const name = document.getElementById('kioskName').value;
            const age = document.getElementById('kioskAge').value;
            const service = document.getElementById('kioskService').value;

            const body = new URLSearchParams({ name, priority: selectedCategory, age, service });
            const res = await fetch('/api/issue', { method: 'POST', body });
            const data = await res.json();

            if (data.success) {
                document.getElementById('passTokenId').textContent = data.tokenId;
                document.getElementById('passCustomerName').textContent = data.customerName;
                document.getElementById('passService').textContent = data.service;
                document.getElementById('passPriority').textContent = selectedCategory + " Priority";
                document.getElementById('passWait').textContent = `~${data.estWait} mins`;

                showToast("Token Issued!", `${data.tokenId} printed for ${data.customerName}`);
                document.getElementById('kioskName').value = '';
                fetchStatus();
            }
        }

        async function tellerCallNext() {
            const body = new URLSearchParams({ counterId: selectedTellerDeskId });
            const res = await fetch('/api/serve', { method: 'POST', body });
            const data = await res.json();

            if (data.success) {
                showToast("Now Calling!", `${data.tokenId} at ${data.counterName}`);
                fetchStatus();
            } else {
                alert(data.error);
            }
        }

        function openCsatModal() {
            document.getElementById('csatModal').style.display = 'flex';
        }

        function closeCsatModal() {
            document.getElementById('csatModal').style.display = 'none';
        }

        async function submitCsat(rating) {
            const curDesk = latestData?.counters?.find(c => c.id === selectedTellerDeskId);
            const tokenId = curDesk?.serving?.id || '';
            const body = new URLSearchParams({ tokenId, rating, comments: `Rated ${rating} stars` });
            await fetch('/api/feedback', { method: 'POST', body });
            closeCsatModal();
            showToast("Feedback Saved", `Customer rated service ${rating} stars!`);
            fetchStatus();
        }

        async function applyAgingTick(minutes) {
            const body = new URLSearchParams({ minutes });
            await fetch('/api/aging/tick', { method: 'POST', body });
            showToast("Aging Tick Applied", `Increased wait time by +${minutes} mins to simulate dynamic starvation prevention.`);
            fetchStatus();
        }

        async function cancelToken(tokenId) {
            if (!confirm(`Cancel token ${tokenId}?`)) return;
            const body = new URLSearchParams({ tokenId });
            await fetch('/api/cancel', { method: 'POST', body });
            fetchStatus();
        }

        async function populateDemoData() {
            await fetch('/api/populate', { method: 'POST' });
            showToast("Demo Loaded", "Loaded 5 realistic test tokens!");
            fetchStatus();
        }

        async function toggleSimulation() {
            await fetch('/api/simulation/toggle', { method: 'POST' });
            fetchStatus();
        }

        function speakAnnouncement(tokenId, deskId) {
            if ('speechSynthesis' in window) {
                try {
                    window.speechSynthesis.cancel();
                    const text = `Attention please: Token ${tokenId.replace('-', ' ')} please proceed to Counter Desk number ${deskId}`;
                    const utterance = new SpeechSynthesisUtterance(text);
                    utterance.rate = 0.95;
                    utterance.pitch = 1.0;
                    window.speechSynthesis.speak(utterance);
                } catch (e) {}
            }
        }

        function showToast(title, body) {
            const toast = document.getElementById('toast');
            document.getElementById('toastTitle').textContent = title;
            document.getElementById('toastBody').textContent = body;
            toast.classList.add('show');
            setTimeout(() => toast.classList.remove('show'), 3500);
        }

        setInterval(fetchStatus, 1500);
        fetchStatus();
    </script>
</body>
</html>
""";
    }
}
