package com.queueapp;

import com.queueapp.exception.CounterUnavailableException;
import com.queueapp.exception.InvalidTokenException;
import com.queueapp.exception.QueueAppException;
import com.queueapp.exception.QueueEmptyException;
import com.queueapp.model.*;
import com.queueapp.service.CounterManager;
import com.queueapp.service.QueueManager;
import com.queueapp.service.ServiceCounter;
import com.queueapp.util.ConsoleFormatter;
import com.queueapp.web.WebServer;

import java.util.List;
import java.util.Scanner;

/**
 * Main Driver Class for the Digital Queue Token Application.
 */
public class Main {
    private static final Scanner scanner = new Scanner(System.in);
    private static final int DEFAULT_COUNTER_COUNT = 3;
    private static final int SIMULATION_SPEED = 2; // 2x speed for testing

    private static QueueManager queueManager;
    private static CounterManager counterManager;

    public static void main(String[] args) {
        queueManager = new QueueManager(DEFAULT_COUNTER_COUNT);
        counterManager = new CounterManager(queueManager, DEFAULT_COUNTER_COUNT, SIMULATION_SPEED);

        // Start Web Dashboard on port 8080
        int webPort = 8080;
        try {
            WebServer webServer = new WebServer(webPort, queueManager, counterManager);
            webServer.start();
        } catch (Exception e) {
            System.out.println("⚠️ Could not start Web Server on port " + webPort + ": " + e.getMessage());
        }

        ConsoleFormatter.printHeader("DIGITAL QUEUE & TOKEN MANAGEMENT SYSTEM (JAVA OOP)");
        System.out.println("⚡ System Initialized with " + DEFAULT_COUNTER_COUNT + " Active Service Desks.");
        System.out.println("🌐 Open in your browser: http://localhost:" + webPort);

        boolean running = true;
        while (running) {
            try {
                ConsoleFormatter.printMenu();
                String input = scanner.nextLine().trim();

                switch (input) {
                    case "1" -> handleIssueToken();
                    case "2" -> handleServeNext();
                    case "3" -> handleQueueStatus();
                    case "4" -> handleEstimatedWaitTime();
                    case "5" -> handleCancelToken();
                    case "6" -> handleLiveSimulation();
                    case "7" -> handlePopulateSampleData();
                    case "8" -> {
                        running = false;
                        counterManager.stopSimulation();
                        System.out.println("\n👋 Thank you for using Digital Queue System. System shutdown complete.");
                    }
                    default -> System.out.println("⚠️ Invalid option! Please select between 1 and 8.");
                }
            } catch (Exception e) {
                System.out.println("❌ Unexpected System Error: " + e.getMessage());
            }
        }
    }

    private static void handleIssueToken() {
        System.out.println("\n--- 🎫 ISSUE NEW TOKEN ---");
        System.out.print("Enter Customer Name: ");
        String name = scanner.nextLine().trim();
        if (name.isEmpty()) {
            System.out.println("❌ Customer name cannot be empty.");
            return;
        }

        System.out.println("Select Customer Category:");
        System.out.println("  [1] VIP Customer (Platinum/Gold)");
        System.out.println("  [2] Senior Citizen (Age 60+)");
        System.out.println("  [3] Regular Customer");
        System.out.print("👉 Choice [1-3]: ");
        String catChoice = scanner.nextLine().trim();

        Customer customer;
        String customerId = "CUST-" + (int)(Math.random() * 9000 + 1000);

        try {
            switch (catChoice) {
                case "1" -> {
                    System.out.print("Enter VIP Tier (e.g., Platinum, Gold) [default: Platinum]: ");
                    String tier = scanner.nextLine().trim();
                    if (tier.isEmpty()) tier = "Platinum";
                    customer = new VIPCustomer(customerId, name, tier);
                }
                case "2" -> {
                    System.out.print("Enter Age: ");
                    int age = Integer.parseInt(scanner.nextLine().trim());
                    customer = new SeniorCustomer(customerId, name, age);
                }
                case "3" -> customer = new RegularCustomer(customerId, name);
                default -> {
                    System.out.println("⚠️ Invalid category choice! Defaulting to Regular Customer.");
                    customer = new RegularCustomer(customerId, name);
                }
            }
        } catch (NumberFormatException e) {
            System.out.println("❌ Invalid age number format. Operation cancelled.");
            return;
        } catch (IllegalArgumentException e) {
            System.out.println("❌ Input Error: " + e.getMessage());
            return;
        }

        System.out.println("Select Service Required:");
        ServiceType[] services = ServiceType.values();
        for (int i = 0; i < services.length; i++) {
            System.out.printf("  [%d] %s%n", i + 1, services[i]);
        }
        System.out.print("👉 Choice [1-" + services.length + "]: ");
        String svcChoice = scanner.nextLine().trim();
        int svcIndex;
        try {
            svcIndex = Integer.parseInt(svcChoice) - 1;
            if (svcIndex < 0 || svcIndex >= services.length) {
                svcIndex = 0;
            }
        } catch (NumberFormatException e) {
            svcIndex = 0;
        }
        ServiceType selectedService = services[svcIndex];

        Token token = queueManager.issueToken(customer, selectedService);

        System.out.println("\n🎉 ================= TOKEN ISSUED =================");
        System.out.println("  🎟️  Token Number     : " + token.getFormattedTokenId());
        System.out.println("  👤 Customer Name    : " + customer.getName() + " (" + customer.getPriorityLevel().getDisplayName() + ")");
        System.out.println("  💼 Service Type     : " + selectedService.getServiceName());
        System.out.println("  ⏱️  Est. Service Time: " + token.getEstimatedServiceMinutes() + " mins");
        try {
            int ewt = queueManager.calculateEstimatedWaitTime(token.getFormattedTokenId());
            System.out.println("  ⏳ Est. Waiting Time: ~" + ewt + " mins (across " + queueManager.getActiveCounterCount() + " counters)");
        } catch (InvalidTokenException ignored) {}
        System.out.println("==================================================");
    }

    private static void handleServeNext() {
        System.out.println("\n--- ⚡ CALL NEXT CUSTOMER ---");
        System.out.print("Enter Counter Desk ID [1-" + counterManager.getActiveCounterCount() + "]: ");
        String idStr = scanner.nextLine().trim();

        try {
            int counterId = Integer.parseInt(idStr);
            ServiceCounter counter = counterManager.getCounter(counterId);

            Token token = counter.serveNextManual();
            System.out.println("\n🔔 ================= NOW CALLING =================");
            System.out.println("  📍 Desk              : " + counter.getCounterName());
            System.out.println("  🎟️  Token Assigned   : " + token.getFormattedTokenId());
            System.out.println("  👤 Customer          : " + token.getCustomer().getName() + " (" + token.getCustomer().getPriorityLevel().getDisplayName() + ")");
            System.out.println("  💼 Service Category  : " + token.getServiceType().getServiceName());
            System.out.println("  ⏱️  Processing Time  : " + token.getEstimatedServiceMinutes() + " mins");
            System.out.println("==================================================");
        } catch (NumberFormatException e) {
            System.out.println("❌ Invalid Counter ID format. Must be an integer.");
        } catch (QueueEmptyException e) {
            System.out.println("⚠️ " + e.getMessage());
        } catch (CounterUnavailableException e) {
            System.out.println("⛔ " + e.getMessage());
        }
    }

    private static void handleQueueStatus() {
        ConsoleFormatter.printHeader("LIVE QUEUE STATUS & DESK MONITOR");
        List<Token> waiting = queueManager.getWaitingTokensSnapshot();
        System.out.println("📋 Waiting in Queue: " + waiting.size() + " customer(s)");
        ConsoleFormatter.printQueueTable(waiting);

        System.out.println("\n🏢 Active Service Desks:");
        ConsoleFormatter.printCounterStatus(counterManager.getAllCounters());
    }

    private static void handleEstimatedWaitTime() {
        System.out.println("\n--- ⏱️ CHECK ESTIMATED WAITING TIME ---");
        System.out.print("Enter Token ID (e.g. VIP-101, REG-102): ");
        String tokenId = scanner.nextLine().trim();

        try {
            int waitTime = queueManager.calculateEstimatedWaitTime(tokenId);
            Token token = queueManager.findTokenById(tokenId);

            System.out.println("\n📊 ================= EWT REPORT =================");
            System.out.println("  🎟️  Token ID     : " + tokenId.toUpperCase());
            if (token != null) {
                System.out.println("  👤 Customer     : " + token.getCustomer().getName());
                System.out.println("  📌 Status       : " + token.getStatus().getDescription());
            }
            System.out.println("  ⏳ Est. Wait Time: " + waitTime + " minutes");
            System.out.println("==================================================");
        } catch (InvalidTokenException e) {
            System.out.println("❌ Error: " + e.getMessage());
        }
    }

    private static void handleCancelToken() {
        System.out.println("\n--- 🚫 CANCEL TOKEN ---");
        System.out.print("Enter Token ID to Cancel: ");
        String tokenId = scanner.nextLine().trim();

        try {
            Token cancelled = queueManager.cancelToken(tokenId);
            System.out.println("✅ Token " + cancelled.getFormattedTokenId() + " for customer " 
                    + cancelled.getCustomer().getName() + " has been successfully CANCELLED.");
        } catch (InvalidTokenException e) {
            System.out.println("❌ Cannot cancel: " + e.getMessage());
        }
    }

    private static void handleLiveSimulation() {
        System.out.println("\n--- 🤖 MULTI-THREADED AUTONOMOUS SIMULATION ---");
        System.out.println("This mode starts concurrent worker threads for all 3 counters.");
        System.out.println("They will automatically poll and process tickets in real-time according to priority.");

        if (queueManager.getWaitingCount() == 0) {
            System.out.println("ℹ️  Adding sample tickets to queue for the simulation...");
            handlePopulateSampleData();
        }

        counterManager.startSimulation();
        System.out.println("\n🚀 Simulation is now RUNNING in background threads.");
        System.out.println("Press [ENTER] at any time to stop simulation and return to main menu...");
        scanner.nextLine();

        counterManager.stopSimulation();
        System.out.println("🛑 Simulation stopped.");
    }

    private static void handlePopulateSampleData() {
        System.out.println("\n🧪 Populating realistic test customers across VIP, Senior, and Regular tiers...");

        // 1. Regular Customer
        Customer reg1 = new RegularCustomer("CUST-101", "John Doe");
        queueManager.issueToken(reg1, ServiceType.QUICK_CASH);

        // 2. Regular Customer with longer service
        Customer reg2 = new RegularCustomer("CUST-102", "Robert Brown");
        queueManager.issueToken(reg2, ServiceType.LOAN_CONSULTATION);

        // 3. Senior Citizen (Higher priority than Regular)
        Customer sen1 = new SeniorCustomer("CUST-201", "Martha Stewart", 68);
        queueManager.issueToken(sen1, ServiceType.ACCOUNT_SERVICES);

        // 4. VIP Platinum (Highest priority - jumps ahead of Regular and Senior)
        Customer vip1 = new VIPCustomer("CUST-301", "Elena Vance", "Platinum");
        queueManager.issueToken(vip1, ServiceType.LOAN_CONSULTATION);

        // 5. Senior Citizen
        Customer sen2 = new SeniorCustomer("CUST-202", "Arthur Pendelton", 72);
        queueManager.issueToken(sen2, ServiceType.GENERAL_INQUIRY);

        System.out.println("✅ Injected 5 test tokens! Check Option [3] to see the priority order dispatch.");
    }
}
