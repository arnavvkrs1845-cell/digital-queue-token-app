package com.queueapp.util;

import com.queueapp.model.Token;
import com.queueapp.service.ServiceCounter;

import java.util.Collection;
import java.util.List;

/**
 * Utility class for formatting CLI output and ASCII UI components.
 */
public class ConsoleFormatter {

    public static void printHeader(String title) {
        System.out.println("\n╔══════════════════════════════════════════════════════════════════════════════╗");
        int padding = (76 - title.length()) / 2;
        System.out.printf("║%s%s%s║%n", " ".repeat(Math.max(0, padding)), title, " ".repeat(Math.max(0, 76 - title.length() - padding)));
        System.out.println("╚══════════════════════════════════════════════════════════════════════════════╝");
    }

    public static void printMenu() {
        System.out.println("\n┌────────────────────────────── MAIN DASHBOARD ────────────────────────────────┐");
        System.out.println("│  [1] 🎫 Issue New Customer Token                                             │");
        System.out.println("│  [2] ⚡ Call Next Token (Manual Counter Dispatch)                            │");
        System.out.println("│  [3] 📊 View Live Queue Status & Counter Dashboard                           │");
        System.out.println("│  [4] ⏱️ Check Estimated Waiting Time (EWT) for a Token                       │");
        System.out.println("│  [5] 🚫 Cancel Waiting Token                                                 │");
        System.out.println("│  [6] 🤖 Run Multi-threaded Live Simulation                                  │");
        System.out.println("│  [7] 🧪 Populate Sample Demonstration Data                                  │");
        System.out.println("│  [8] 💾 MySQL Database Operations & SQL File Status                          │");
        System.out.println("│  [9] 🚪 Exit System                                                          │");
        System.out.println("└──────────────────────────────────────────────────────────────────────────────┘");
        System.out.print("👉 Enter selection [1-9]: ");
    }

    public static void printQueueTable(List<Token> tokens) {
        if (tokens.isEmpty()) {
            System.out.println("ℹ️  Queue is currently EMPTY. All customers have been served!");
            return;
        }

        System.out.println("\n┌──────────┬──────────────────────┬──────────────────────┬─────────────┬───────────┬─────────┐");
        System.out.println("│ Token ID │ Customer Name        │ Category / Priority  │ Issue Time  │ Est. Time │ Status  │");
        System.out.println("├──────────┼──────────────────────┼──────────────────────┼─────────────┼───────────┼─────────┤");

        for (Token t : tokens) {
            System.out.printf("│ %-8s │ %-20s │ %-20s │ %-11s │ %-7d m │ %-7s │%n",
                    t.getFormattedTokenId(),
                    truncate(t.getCustomer().getName(), 20),
                    truncate(t.getCustomer().getPriorityLevel().getDisplayName(), 20),
                    t.getFormattedIssueTime(),
                    t.getEstimatedServiceMinutes(),
                    t.getStatus().name());
        }
        System.out.println("└──────────┴──────────────────────┴──────────────────────┴─────────────┴───────────┴─────────┘");
    }

    public static void printCounterStatus(Collection<ServiceCounter> counters) {
        System.out.println("\n┌──────────┬──────────────────────┬─────────────────┬─────────────────┬──────────────┐");
        System.out.println("│ Desk ID  │ Desk Name            │ Current Status  │ Serving Token   │ Total Served │");
        System.out.println("├──────────┼──────────────────────┼─────────────────┼─────────────────┼──────────────┤");

        for (ServiceCounter c : counters) {
            Token current = c.getCurrentServingToken();
            String servingStr = (current != null) ? current.getFormattedTokenId() : "--";
            String statusStr = c.isBusy() ? "🔴 BUSY" : "🟢 IDLE / READY";

            System.out.printf("│ #%-7d │ %-20s │ %-15s │ %-15s │ %-12d │%n",
                    c.getCounterId(),
                    truncate(c.getCounterName(), 20),
                    statusStr,
                    servingStr,
                    c.getServedCount());
        }
        System.out.println("└──────────┴──────────────────────┴─────────────────┴─────────────────┴──────────────┘");
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) return "";
        if (val.length() <= maxLen) return val;
        return val.substring(0, maxLen - 2) + "..";
    }
}
