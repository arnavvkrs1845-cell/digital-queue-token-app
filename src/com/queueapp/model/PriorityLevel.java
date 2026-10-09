package com.queueapp.model;

/**
 * Priority levels for queue scheduling.
 * Lower rank value indicates higher priority (1 is highest priority).
 */
public enum PriorityLevel {
    VIP(1, "VIP Priority"),
    SENIOR(2, "Senior Citizen Priority"),
    REGULAR(3, "Regular Priority");

    private final int rank;
    private final String displayName;

    PriorityLevel(int rank, String displayName) {
        this.rank = rank;
        this.displayName = displayName;
    }

    public int getRank() {
        return rank;
    }

    public String getDisplayName() {
        return displayName;
    }

    @Override
    public String toString() {
        return displayName + " (Rank: " + rank + ")";
    }
}
