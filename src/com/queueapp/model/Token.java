package com.queueapp.model;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Represents a Queue Token assigned to a customer.
 * Implements Comparable for natural ordering inside a PriorityQueue.
 */
public class Token implements Comparable<Token> {
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final int sequenceNumber;
    private final String formattedTokenId; // e.g. "VIP-101", "SEN-102", "REG-103"
    private final Customer customer;
    private final ServiceType serviceType;
    private final LocalDateTime issueTime;
    private final int estimatedServiceMinutes;

    private TokenStatus status;
    private Integer assignedCounterId;
    private LocalDateTime serviceStartTime;
    private LocalDateTime serviceEndTime;

    public Token(int sequenceNumber, Customer customer, ServiceType serviceType) {
        this.sequenceNumber = sequenceNumber;
        this.customer = Objects.requireNonNull(customer, "Customer cannot be null for a token.");
        this.serviceType = Objects.requireNonNull(serviceType, "ServiceType cannot be null.");
        this.issueTime = LocalDateTime.now();
        this.status = TokenStatus.WAITING;

        // Build a readable Token ID like VIP-1001, SNR-1002, REG-1003
        String prefix = switch (customer.getPriorityLevel()) {
            case VIP -> "VIP";
            case SENIOR -> "SNR";
            case REGULAR -> "REG";
        };
        this.formattedTokenId = String.format("%s-%03d", prefix, sequenceNumber);
        this.estimatedServiceMinutes = customer.calculateEstimatedServiceMinutes(serviceType);
    }

    public int getSequenceNumber() {
        return sequenceNumber;
    }

    public String getFormattedTokenId() {
        return formattedTokenId;
    }

    public Customer getCustomer() {
        return customer;
    }

    public ServiceType getServiceType() {
        return serviceType;
    }

    public LocalDateTime getIssueTime() {
        return issueTime;
    }

    public String getFormattedIssueTime() {
        return issueTime.format(TIME_FORMATTER);
    }

    public int getEstimatedServiceMinutes() {
        return estimatedServiceMinutes;
    }

    public TokenStatus getStatus() {
        return status;
    }

    public void setStatus(TokenStatus status) {
        this.status = status;
    }

    public Integer getAssignedCounterId() {
        return assignedCounterId;
    }

    public void markServing(int counterId) {
        this.assignedCounterId = counterId;
        this.status = TokenStatus.SERVING;
        this.serviceStartTime = LocalDateTime.now();
    }

    public void markCompleted() {
        this.status = TokenStatus.COMPLETED;
        this.serviceEndTime = LocalDateTime.now();
    }

    public void markCancelled() {
        this.status = TokenStatus.CANCELLED;
        this.serviceEndTime = LocalDateTime.now();
    }

    public LocalDateTime getServiceStartTime() {
        return serviceStartTime;
    }

    public LocalDateTime getServiceEndTime() {
        return serviceEndTime;
    }

    /**
     * Natural comparator for PriorityQueue ordering.
     * Highest priority (lowest rank number) comes first.
     * For identical priority tiers, FIFO order (sequenceNumber) is preserved.
     */
    @Override
    public int compareTo(Token other) {
        if (other == null) return 1;

        int priorityComparison = Integer.compare(
                this.customer.getPriorityLevel().getRank(),
                other.customer.getPriorityLevel().getRank()
        );

        if (priorityComparison != 0) {
            return priorityComparison;
        }

        // Secondary tie-breaker: FIFO order by arrival/sequence number
        return Integer.compare(this.sequenceNumber, other.sequenceNumber);
    }

    @Override
    public String toString() {
        return String.format("Token[%s | %s | %s | %s mins | Status: %s]",
                formattedTokenId, customer.getName(), serviceType.getServiceName(),
                estimatedServiceMinutes, status);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Token)) return false;
        Token token = (Token) o;
        return sequenceNumber == token.sequenceNumber && formattedTokenId.equals(token.formattedTokenId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sequenceNumber, formattedTokenId);
    }
}
