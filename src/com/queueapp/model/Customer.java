package com.queueapp.model;

import java.util.Objects;

/**
 * Abstract Customer base class demonstrating Encapsulation and Abstraction.
 * Specific customer types inherit from this class and provide specialized behavior.
 */
public abstract class Customer {
    private final String customerId;
    private final String name;
    private final PriorityLevel priorityLevel;

    /**
     * Parameterized constructor with defensive validations.
     */
    public Customer(String customerId, String name, PriorityLevel priorityLevel) {
        if (customerId == null || customerId.trim().isEmpty()) {
            throw new IllegalArgumentException("Customer ID cannot be null or empty.");
        }
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Customer name cannot be null or empty.");
        }
        this.customerId = customerId.trim();
        this.name = name.trim();
        this.priorityLevel = Objects.requireNonNull(priorityLevel, "PriorityLevel cannot be null.");
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getName() {
        return name;
    }

    public PriorityLevel getPriorityLevel() {
        return priorityLevel;
    }

    /**
     * Abstract method implemented by subclasses to calculate estimated service time
     * based on customer tier attributes (Polymorphism).
     */
    public abstract int calculateEstimatedServiceMinutes(ServiceType serviceType);

    /**
     * Abstract method to obtain customer profile description.
     */
    public abstract String getCustomerProfileSummary();

    @Override
    public String toString() {
        return String.format("[%s] %s (%s)", customerId, name, priorityLevel.getDisplayName());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Customer)) return false;
        Customer customer = (Customer) o;
        return customerId.equals(customer.customerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(customerId);
    }
}
