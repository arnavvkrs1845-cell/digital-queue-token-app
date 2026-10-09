package com.queueapp.web;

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
 * Built-in Lightweight HTTP Server & REST API bridge for the Java OOP Queue System.
 * Hosts the interactive Web UI and real-time backend endpoints on localhost.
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

        // Webpage endpoint
        server.createContext("/", new StaticPageHandler());

        // REST API endpoints
        server.createContext("/api/status", new StatusHandler());
        server.createContext("/api/issue", new IssueTokenHandler());
        server.createContext("/api/serve", new ServeTokenHandler());
        server.createContext("/api/cancel", new CancelTokenHandler());
        server.createContext("/api/ewt", new EwtHandler());
        server.createContext("/api/populate", new PopulateHandler());
        server.createContext("/api/simulation/toggle", new SimulationToggleHandler());

        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
        System.out.println("🌐 Web Dashboard successfully launched at: http://localhost:" + port);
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
            String html = getIndexHtml();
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

            StringBuilder json = new StringBuilder();
            json.append("{");
            json.append("\"simulationRunning\":").append(counterManager.isSimulationRunning()).append(",");
            json.append("\"waitingCount\":").append(waiting.size()).append(",");
            json.append("\"activeCounters\":").append(counters.size()).append(",");

            // Waiting tokens array
            json.append("\"waitingTokens\":[");
            for (int i = 0; i < waiting.size(); i++) {
                Token t = waiting.get(i);
                if (i > 0) json.append(",");
                json.append("{")
                        .append("\"id\":\"").append(escapeJson(t.getFormattedTokenId())).append("\",")
                        .append("\"name\":\"").append(escapeJson(t.getCustomer().getName())).append("\",")
                        .append("\"priority\":\"").append(escapeJson(t.getCustomer().getPriorityLevel().name())).append("\",")
                        .append("\"priorityLabel\":\"").append(escapeJson(t.getCustomer().getPriorityLevel().getDisplayName())).append("\",")
                        .append("\"service\":\"").append(escapeJson(t.getServiceType().getServiceName())).append("\",")
                        .append("\"time\":\"").append(t.getFormattedIssueTime()).append("\",")
                        .append("\"estMinutes\":").append(t.getEstimatedServiceMinutes()).append(",")
                        .append("\"status\":\"").append(t.getStatus().name()).append("\"")
                        .append("}");
            }
            json.append("],");

            // Counters array
            json.append("\"counters\":[");
            int cIndex = 0;
            for (ServiceCounter c : counters) {
                if (cIndex > 0) json.append(",");
                Token cur = c.getCurrentServingToken();
                json.append("{")
                        .append("\"id\":").append(c.getCounterId()).append(",")
                        .append("\"name\":\"").append(escapeJson(c.getCounterName())).append("\",")
                        .append("\"isBusy\":").append(c.isBusy()).append(",")
                        .append("\"servedCount\":").append(c.getServedCount()).append(",");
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
            String priorityType = params.getOrDefault("priority", "REGULAR").trim().toUpperCase();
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

            String json = String.format("{\"success\":true,\"tokenId\":\"%s\",\"customerName\":\"%s\",\"priority\":\"%s\",\"estWait\":%d}",
                    token.getFormattedTokenId(), escapeJson(customer.getName()), customer.getPriorityLevel().name(), ewt);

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
                String json = String.format("{\"success\":true,\"tokenId\":\"%s\",\"customer\":\"%s\",\"counterId\":%d,\"counterName\":\"%s\"}",
                        served.getFormattedTokenId(), escapeJson(served.getCustomer().getName()), counter.getCounterId(), escapeJson(counter.getCounterName()));
                sendJsonResponse(exchange, 200, json);
            } catch (QueueEmptyException e) {
                sendJsonResponse(exchange, 400, "{\"success\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
            } catch (CounterUnavailableException e) {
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

    private class PopulateHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }

            queueManager.issueToken(new RegularCustomer("CUST-101", "John Doe"), ServiceType.QUICK_CASH);
            queueManager.issueToken(new RegularCustomer("CUST-102", "Robert Brown"), ServiceType.LOAN_CONSULTATION);
            queueManager.issueToken(new SeniorCustomer("CUST-201", "Martha Stewart", 68), ServiceType.ACCOUNT_SERVICES);
            queueManager.issueToken(new VIPCustomer("CUST-301", "Elena Vance", "Platinum"), ServiceType.LOAN_CONSULTATION);
            queueManager.issueToken(new SeniorCustomer("CUST-202", "Arthur Pendelton", 72), ServiceType.GENERAL_INQUIRY);

            sendJsonResponse(exchange, 200, "{\"success\":true,\"message\":\"Sample test tokens populated successfully!\"}");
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
                    // Seed if empty
                    queueManager.issueToken(new RegularCustomer("CUST-101", "John Doe"), ServiceType.QUICK_CASH);
                    queueManager.issueToken(new SeniorCustomer("CUST-201", "Martha Stewart", 68), ServiceType.ACCOUNT_SERVICES);
                    queueManager.issueToken(new VIPCustomer("CUST-301", "Elena Vance", "Platinum"), ServiceType.LOAN_CONSULTATION);
                }
                counterManager.startSimulation();
            }

            sendJsonResponse(exchange, 200, "{\"success\":true,\"running\":" + counterManager.isSimulationRunning() + "}");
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
    <title>Digital Queue & Token Management System | Java OOP</title>
    <link rel="preconnect" href="https://fonts.googleapis.com">
    <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
    <link href="https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@400;500;600;700;800&display=swap" rel="stylesheet">
    <style>
        :root {
            --bg-primary: #0b0f19;
            --bg-secondary: #131b2e;
            --bg-card: rgba(23, 32, 54, 0.7);
            --border: rgba(255, 255, 255, 0.08);
            --border-hover: rgba(99, 102, 241, 0.4);
            --text-main: #f8fafc;
            --text-muted: #94a3b8;
            --primary: #6366f1;
            --primary-hover: #4f46e5;
            --vip-badge: linear-gradient(135deg, #f59e0b, #d97706);
            --senior-badge: linear-gradient(135deg, #06b6d4, #0891b2);
            --regular-badge: linear-gradient(135deg, #64748b, #475569);
            --success: #10b981;
            --danger: #ef4444;
            --radius-lg: 16px;
            --radius-md: 10px;
        }

        * {
            box-sizing: border-box;
            margin: 0;
            padding: 0;
            font-family: 'Plus Jakarta Sans', sans-serif;
        }

        body {
            background-color: var(--bg-primary);
            color: var(--text-main);
            min-height: 100vh;
            background-image: 
                radial-gradient(at 0% 0%, rgba(99, 102, 241, 0.15) 0px, transparent 50%),
                radial-gradient(at 100% 100%, rgba(16, 185, 129, 0.1) 0px, transparent 50%);
            background-attachment: fixed;
            padding: 24px;
        }

        .container {
            max-width: 1400px;
            margin: 0 auto;
        }

        header {
            display: flex;
            justify-content: space-between;
            align-items: center;
            padding-bottom: 24px;
            border-bottom: 1px solid var(--border);
            margin-bottom: 28px;
            flex-wrap: wrap;
            gap: 16px;
        }

        .logo-area {
            display: flex;
            align-items: center;
            gap: 12px;
        }

        .logo-icon {
            width: 48px;
            height: 48px;
            background: linear-gradient(135deg, #6366f1, #8b5cf6);
            border-radius: 12px;
            display: flex;
            align-items: center;
            justify-content: center;
            font-size: 24px;
            box-shadow: 0 8px 24px rgba(99, 102, 241, 0.3);
        }

        h1 {
            font-size: 1.5rem;
            font-weight: 800;
            letter-spacing: -0.02em;
        }

        .subtitle {
            font-size: 0.875rem;
            color: var(--text-muted);
        }

        .top-actions {
            display: flex;
            gap: 12px;
        }

        .btn {
            background: var(--bg-secondary);
            border: 1px solid var(--border);
            color: var(--text-main);
            padding: 10px 18px;
            border-radius: var(--radius-md);
            font-weight: 600;
            font-size: 0.875rem;
            cursor: pointer;
            transition: all 0.2s ease;
            display: inline-flex;
            align-items: center;
            gap: 8px;
        }

        .btn:hover {
            border-color: var(--border-hover);
            transform: translateY(-1px);
        }

        .btn-primary {
            background: linear-gradient(135deg, var(--primary), #8b5cf6);
            border: none;
            box-shadow: 0 4px 14px rgba(99, 102, 241, 0.35);
        }

        .btn-primary:hover {
            opacity: 0.95;
            box-shadow: 0 6px 20px rgba(99, 102, 241, 0.45);
        }

        .btn-success {
            background: linear-gradient(135deg, #10b981, #059669);
            border: none;
        }

        .grid {
            display: grid;
            grid-template-columns: 380px 1fr;
            gap: 24px;
        }

        @media (max-width: 1024px) {
            .grid {
                grid-template-columns: 1fr;
            }
        }

        .card {
            background: var(--bg-card);
            backdrop-filter: blur(16px);
            border: 1px solid var(--border);
            border-radius: var(--radius-lg);
            padding: 24px;
            box-shadow: 0 8px 32px rgba(0, 0, 0, 0.2);
            margin-bottom: 24px;
        }

        .card-header {
            display: flex;
            justify-content: space-between;
            align-items: center;
            margin-bottom: 20px;
        }

        .card-title {
            font-size: 1.125rem;
            font-weight: 700;
            display: flex;
            align-items: center;
            gap: 10px;
        }

        .form-group {
            margin-bottom: 16px;
        }

        label {
            display: block;
            font-size: 0.8125rem;
            font-weight: 600;
            color: var(--text-muted);
            margin-bottom: 8px;
            text-transform: uppercase;
            letter-spacing: 0.05em;
        }

        input, select {
            width: 100%;
            background: #0f172a;
            border: 1px solid var(--border);
            color: var(--text-main);
            padding: 12px 16px;
            border-radius: var(--radius-md);
            font-size: 0.9375rem;
            outline: none;
            transition: border-color 0.2s;
        }

        input:focus, select:focus {
            border-color: var(--primary);
        }

        /* Counters Section */
        .counters-grid {
            display: grid;
            grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
            gap: 16px;
            margin-bottom: 24px;
        }

        .counter-card {
            background: rgba(15, 23, 42, 0.7);
            border: 1px solid var(--border);
            border-radius: var(--radius-lg);
            padding: 20px;
            transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1);
            position: relative;
            overflow: hidden;
        }

        .counter-card.busy {
            border-color: rgba(245, 158, 11, 0.4);
            box-shadow: 0 0 20px rgba(245, 158, 11, 0.1);
        }

        .counter-card.idle {
            border-color: rgba(16, 185, 129, 0.3);
        }

        .counter-header {
            display: flex;
            justify-content: space-between;
            align-items: center;
            margin-bottom: 12px;
        }

        .counter-name {
            font-weight: 700;
            font-size: 1rem;
        }

        .status-dot {
            width: 8px;
            height: 8px;
            border-radius: 50%;
            display: inline-block;
            margin-right: 6px;
        }

        .status-dot.idle { background: var(--success); box-shadow: 0 0 8px var(--success); }
        .status-dot.busy { background: #f59e0b; box-shadow: 0 0 8px #f59e0b; }

        .counter-serving-box {
            background: rgba(255, 255, 255, 0.03);
            border-radius: var(--radius-md);
            padding: 12px;
            margin: 12px 0;
            text-align: center;
            min-height: 74px;
            display: flex;
            flex-direction: column;
            justify-content: center;
        }

        .serving-token-id {
            font-size: 1.25rem;
            font-weight: 800;
            color: #38bdf8;
            letter-spacing: 0.05em;
        }

        .serving-customer-name {
            font-size: 0.8125rem;
            color: var(--text-muted);
        }

        .counter-footer {
            display: flex;
            justify-content: space-between;
            align-items: center;
            margin-top: 8px;
        }

        .stats-text {
            font-size: 0.75rem;
            color: var(--text-muted);
        }

        /* Queue Table */
        .table-responsive {
            overflow-x: auto;
        }

        table {
            width: 100%;
            border-collapse: collapse;
            text-align: left;
        }

        th {
            font-size: 0.75rem;
            text-transform: uppercase;
            letter-spacing: 0.05em;
            color: var(--text-muted);
            padding: 12px 16px;
            border-bottom: 1px solid var(--border);
        }

        td {
            padding: 14px 16px;
            font-size: 0.875rem;
            border-bottom: 1px solid rgba(255, 255, 255, 0.04);
        }

        tr:hover td {
            background: rgba(255, 255, 255, 0.02);
        }

        .badge {
            display: inline-block;
            padding: 4px 10px;
            border-radius: 9999px;
            font-size: 0.75rem;
            font-weight: 700;
            letter-spacing: 0.03em;
        }

        .badge-vip { background: var(--vip-badge); color: #fff; }
        .badge-senior { background: var(--senior-badge); color: #fff; }
        .badge-regular { background: var(--regular-badge); color: #fff; }

        .token-cell {
            font-weight: 700;
            font-size: 0.9375rem;
            color: #38bdf8;
        }

        .empty-state {
            text-align: center;
            padding: 40px 20px;
            color: var(--text-muted);
        }

        .announcement-toast {
            position: fixed;
            bottom: 24px;
            right: 24px;
            background: #1e1b4b;
            border: 1px solid #6366f1;
            padding: 16px 20px;
            border-radius: var(--radius-lg);
            box-shadow: 0 10px 30px rgba(0, 0, 0, 0.5);
            display: flex;
            align-items: center;
            gap: 12px;
            transform: translateY(150%);
            transition: transform 0.3s ease;
            z-index: 100;
        }

        .announcement-toast.show {
            transform: translateY(0);
        }
    </style>
</head>
<body>
    <div class="container">
        <header>
            <div class="logo-area">
                <div class="logo-icon">🎟️</div>
                <div>
                    <h1>Digital Queue & Priority Token Management</h1>
                    <div class="subtitle">Multi-threaded Concurrent Java OOP Backend Simulator</div>
                </div>
            </div>
            <div class="top-actions">
                <button class="btn" onclick="populateSampleData()">🧪 Load Demo Data</button>
                <button class="btn btn-success" id="simBtn" onclick="toggleSimulation()">🤖 Start Auto Simulation</button>
            </div>
        </header>

        <div class="grid">
            <!-- Sidebar / Issue Token Form -->
            <div>
                <div class="card">
                    <div class="card-header">
                        <div class="card-title">🎫 Issue New Token</div>
                    </div>
                    <form id="tokenForm" onsubmit="handleFormSubmit(event)">
                        <div class="form-group">
                            <label>Customer Full Name</label>
                            <input type="text" id="custName" placeholder="e.g. Alice Walker" required>
                        </div>
                        <div class="form-group">
                            <label>Priority Category</label>
                            <select id="prioritySelect" onchange="handlePriorityChange()">
                                <option value="REGULAR">Regular Customer (Standard FIFO)</option>
                                <option value="SENIOR">Senior Citizen (Priority Level 2)</option>
                                <option value="VIP">VIP Client (Priority Level 1 - Top)</option>
                            </select>
                        </div>
                        <div class="form-group" id="tierGroup" style="display:none;">
                            <label>VIP Membership Tier</label>
                            <select id="vipTier">
                                <option value="Platinum">Platinum Executive</option>
                                <option value="Gold">Gold VIP</option>
                            </select>
                        </div>
                        <div class="form-group" id="ageGroup" style="display:none;">
                            <label>Senior Citizen Age</label>
                            <input type="number" id="seniorAge" min="60" max="110" value="68">
                        </div>
                        <div class="form-group">
                            <label>Service Desk Request</label>
                            <select id="serviceSelect">
                                <option value="QUICK_CASH">Quick Cash / Deposit (~3 mins)</option>
                                <option value="ACCOUNT_SERVICES">Account Opening & Updates (~8 mins)</option>
                                <option value="LOAN_CONSULTATION">Loan & Advisory (~15 mins)</option>
                                <option value="GENERAL_INQUIRY">General Inquiry (~5 mins)</option>
                            </select>
                        </div>
                        <button type="submit" class="btn btn-primary" style="width:100%; justify-content:center;">
                            ✨ Generate Priority Token
                        </button>
                    </form>
                </div>

                <!-- Check EWT Widget -->
                <div class="card">
                    <div class="card-header">
                        <div class="card-title">⏱️ Check Estimated Wait Time</div>
                    </div>
                    <div style="display:flex; gap:8px;">
                        <input type="text" id="ewtTokenInput" placeholder="e.g. VIP-101 or REG-102">
                        <button class="btn btn-primary" onclick="queryEwt()">Check</button>
                    </div>
                    <div id="ewtResult" style="margin-top:14px; font-size:0.875rem; color:var(--text-muted);"></div>
                </div>
            </div>

            <!-- Main Content Area -->
            <div>
                <!-- Service Desks Overview -->
                <div class="card">
                    <div class="card-header">
                        <div class="card-title">🏢 Multi-Threaded Service Desks</div>
                        <div style="font-size:0.8125rem; color:var(--text-muted);" id="activeCountText">3 Active Desks</div>
                    </div>
                    <div class="counters-grid" id="countersContainer">
                        <!-- Populated by JS -->
                    </div>
                </div>

                <!-- Live Priority Queue Table -->
                <div class="card">
                    <div class="card-header">
                        <div class="card-title">📊 Live Priority Queue Schedule</div>
                        <div class="badge" id="waitingCountBadge" style="background:#312e81; color:#c7d2fe;">0 Waiting</div>
                    </div>
                    <div class="table-responsive">
                        <table>
                            <thead>
                                <tr>
                                    <th>Rank Order</th>
                                    <th>Token ID</th>
                                    <th>Customer Name</th>
                                    <th>Priority Tier</th>
                                    <th>Service Required</th>
                                    <th>Issue Time</th>
                                    <th>Est. Duration</th>
                                    <th>Action</th>
                                </tr>
                            </thead>
                            <tbody id="queueTableBody">
                                <tr>
                                    <td colspan="8" class="empty-state">No customers in queue. Issue a token to get started!</td>
                                </tr>
                            </tbody>
                        </table>
                    </div>
                </div>
            </div>
        </div>
    </div>

    <!-- Announcement Toast -->
    <div id="toast" class="announcement-toast">
        <span style="font-size:24px;">🔔</span>
        <div>
            <div style="font-weight:700;" id="toastTitle">Now Calling</div>
            <div style="font-size:0.875rem; color:#c7d2fe;" id="toastBody">Token VIP-101 at Counter #1</div>
        </div>
    </div>

    <script>
        let isSimulating = false;

        function handlePriorityChange() {
            const val = document.getElementById('prioritySelect').value;
            document.getElementById('tierGroup').style.display = (val === 'VIP') ? 'block' : 'none';
            document.getElementById('ageGroup').style.display = (val === 'SENIOR') ? 'block' : 'none';
        }

        async function fetchStatus() {
            try {
                const res = await fetch('/api/status');
                const data = await res.json();
                renderDashboard(data);
            } catch (err) {
                console.error("Status fetch error:", err);
            }
        }

        function renderDashboard(data) {
            // Update Simulation button
            isSimulating = data.simulationRunning;
            const simBtn = document.getElementById('simBtn');
            if (isSimulating) {
                simBtn.className = "btn btn-primary";
                simBtn.innerHTML = "🛑 Stop Auto Simulation";
            } else {
                simBtn.className = "btn btn-success";
                simBtn.innerHTML = "🤖 Start Auto Simulation";
            }

            // Update Counters
            const countersDiv = document.getElementById('countersContainer');
            countersDiv.innerHTML = data.counters.map(c => `
                <div class="counter-card ${c.isBusy ? 'busy' : 'idle'}">
                    <div class="counter-header">
                        <span class="counter-name">${c.name}</span>
                        <span>
                            <span class="status-dot ${c.isBusy ? 'busy' : 'idle'}"></span>
                            <span style="font-size:0.75rem; font-weight:600; color: ${c.isBusy ? '#f59e0b' : '#10b981'}">
                                ${c.isBusy ? 'BUSY' : 'READY'}
                            </span>
                        </span>
                    </div>
                    <div class="counter-serving-box">
                        ${c.serving ? `
                            <div class="serving-token-id">${c.serving.id}</div>
                            <div class="serving-customer-name">${c.serving.name} (${c.serving.service})</div>
                        ` : `
                            <div style="color:var(--text-muted); font-size:0.875rem;">Waiting for Customer</div>
                        `}
                    </div>
                    <div class="counter-footer">
                        <span class="stats-text">Served: <strong>${c.servedCount}</strong></span>
                        <button class="btn" style="padding:6px 12px; font-size:0.75rem;" 
                                onclick="serveNextManual(${c.id})" ${c.isBusy ? 'disabled' : ''}>
                            ⚡ Call Next
                        </button>
                    </div>
                </div>
            `).join('');

            // Update Queue Table
            const tbody = document.getElementById('queueTableBody');
            document.getElementById('waitingCountBadge').textContent = `${data.waitingCount} Waiting`;

            if (!data.waitingTokens || data.waitingTokens.length === 0) {
                tbody.innerHTML = `<tr><td colspan="8" class="empty-state">🎉 Queue is currently empty. All customers have been served!</td></tr>`;
            } else {
                tbody.innerHTML = data.waitingTokens.map((t, idx) => `
                    <tr>
                        <td style="font-weight:700; color: #818cf8;">#${idx + 1}</td>
                        <td class="token-cell">${t.id}</td>
                        <td style="font-weight:600;">${t.name}</td>
                        <td>
                            <span class="badge badge-${t.priority.toLowerCase()}">${t.priorityLabel}</span>
                        </td>
                        <td>${t.service}</td>
                        <td style="color:var(--text-muted);">${t.time}</td>
                        <td>~${t.estMinutes} mins</td>
                        <td>
                            <button class="btn" style="padding:4px 8px; font-size:0.75rem; color:#ef4444;" 
                                    onclick="cancelToken('${t.id}')">Cancel</button>
                        </td>
                    </tr>
                `).join('');
            }
        }

        async function handleFormSubmit(e) {
            e.preventDefault();
            const name = document.getElementById('custName').value;
            const priority = document.getElementById('prioritySelect').value;
            const tier = document.getElementById('vipTier').value;
            const age = document.getElementById('seniorAge').value;
            const service = document.getElementById('serviceSelect').value;

            const body = new URLSearchParams({ name, priority, tier, age, service });
            const res = await fetch('/api/issue', { method: 'POST', body });
            const data = await res.json();

            if (data.success) {
                showToast("Token Issued!", `${data.tokenId} for ${data.customerName} (~${data.estWait} mins wait)`);
                document.getElementById('custName').value = '';
                fetchStatus();
            }
        }

        async function serveNextManual(counterId) {
            const body = new URLSearchParams({ counterId });
            const res = await fetch('/api/serve', { method: 'POST', body });
            const data = await res.json();

            if (data.success) {
                showToast("Now Calling!", `Token ${data.tokenId} at ${data.counterName}`);
                fetchStatus();
            } else {
                alert(data.error);
            }
        }

        async function cancelToken(tokenId) {
            if (!confirm(`Are you sure you want to cancel token ${tokenId}?`)) return;
            const body = new URLSearchParams({ tokenId });
            const res = await fetch('/api/cancel', { method: 'POST', body });
            const data = await res.json();
            if (data.success) {
                fetchStatus();
            } else {
                alert(data.error);
            }
        }

        async function queryEwt() {
            const tokenId = document.getElementById('ewtTokenInput').value.trim();
            if (!tokenId) return;
            const res = await fetch(`/api/ewt?tokenId=${encodeURIComponent(tokenId)}`);
            const data = await res.json();
            const resultDiv = document.getElementById('ewtResult');
            if (data.success) {
                resultDiv.innerHTML = `<span style="color:#10b981; font-weight:700;">✅ Token ${data.tokenId}:</span> Estimated Waiting Time is <strong>~${data.ewt} minutes</strong>.`;
            } else {
                resultDiv.innerHTML = `<span style="color:#ef4444;">❌ ${data.error}</span>`;
            }
        }

        async function populateSampleData() {
            await fetch('/api/populate', { method: 'POST' });
            showToast("Demo Loaded", "Populated 5 realistic VIP, Senior, and Regular tokens!");
            fetchStatus();
        }

        async function toggleSimulation() {
            await fetch('/api/simulation/toggle', { method: 'POST' });
            fetchStatus();
        }

        function showToast(title, body) {
            const toast = document.getElementById('toast');
            document.getElementById('toastTitle').textContent = title;
            document.getElementById('toastBody').textContent = body;
            toast.classList.add('show');
            setTimeout(() => toast.classList.remove('show'), 3500);
        }

        // Auto-refresh poll every 1.5 seconds for real-time reactivity
        setInterval(fetchStatus, 1500);
        fetchStatus();
    </script>
</body>
</html>
""";
    }
}
