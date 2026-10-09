package com.queueapp.model;

/**
 * Lifecycle states of a token in the queue system.
 */
public enum TokenStatus {
    WAITING("In Queue"),
    SERVING("Currently Being Served"),
    COMPLETED("Service Completed"),
    CANCELLED("Cancelled");

    private final String description;

    TokenStatus(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
