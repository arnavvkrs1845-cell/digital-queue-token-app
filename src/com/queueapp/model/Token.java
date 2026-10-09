package com.queueapp.model;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Represents a Queue Token assigned to a customer.
 * Implements Comparable for natural ordering inside a PriorityQueue,
 * augmented with an Anti-Starvation Dynamic SLA Aging mechanism.
 */
public class Token implements Comparable<Token> {
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final int sequenceNumber;
    private final String formattedTokenId; // e.g. "VIP-101", "SNR-102", "REG-103"
    private final Customer customer;
    private final ServiceType serviceType;
    private final LocalDateTime issueTime;
    private final int estimatedServiceMinutes;
    private final int slaTargetMinutes; // Maximum tolerated wait SLA before penalty

    private int simulatedAgingBonusMinutes; // For simulated or real elapsed wait time
    private TokenStatus status;
    private Integer assignedCounterId;
    private LocalDateTime serviceStartTime;
    private LocalDateTime serviceEndTime;
    private CustomerFeedback feedback;

    public Token(int sequenceNumber, Customer customer, ServiceType serviceType) {
        this.sequenceNumber = sequenceNumber;
        this.customer = Objects.requireNonNull(customer, "Customer cannot be null for a token.");
        this.serviceType = Objects.requireNonNull(serviceType, "ServiceType cannot be null.");
        this.issueTime = LocalDateTime.now();
        this.status = TokenStatus.WAITING;
        this.simulatedAgingBonusMinutes = 0;

        String prefix = switch (customer.getPriorityLevel()) {
            case VIP -> "VIP";
            case SENIOR -> "SNR";
            case REGULAR -> "REG";
        };
        this.formattedTokenId = String.format("%s-%03d", prefix, sequenceNumber);
        this.estimatedServiceMinutes = customer.calculateEstimatedServiceMinutes(serviceType);

        // Strict SLA targets per tier
        this.slaTargetMinutes = switch (customer.getPriorityLevel()) {
            case VIP -> 5;
            case SENIOR -> 8;
            case REGULAR -> 12;
        };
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

    public int getSlaTargetMinutes() {
        return slaTargetMinutes;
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

    public void addSimulatedWaitAging(int minutes) {
        this.simulatedAgingBonusMinutes += Math.max(0, minutes);
    }

    public long getActualElapsedWaitMinutes() {
        if (status == TokenStatus.WAITING) {
            return Duration.between(issueTime, LocalDateTime.now()).toMinutes() + simulatedAgingBonusMinutes;
        } else if (serviceStartTime != null) {
            return Duration.between(issueTime, serviceStartTime).toMinutes() + simulatedAgingBonusMinutes;
        }
        return simulatedAgingBonusMinutes;
    }

    /**
     * Anti-Starvation Dynamic SLA Aging Formula:
     * Effective Score = Base Priority Rank - (Elapsed Wait Minutes / 6.0)
     * As wait time grows, effective score decreases, pulling the token to the front of the queue.
     */
    public double getEffectivePriorityScore() {
        double baseRank = customer.getPriorityLevel().getRank();
        double waitFactor = getActualElapsedWaitMinutes() / 6.0;
        return Math.max(0.1, baseRank - waitFactor);
    }

    public boolean isSlaBreached() {
        return getActualElapsedWaitMinutes() > slaTargetMinutes;
    }

    public CustomerFeedback getFeedback() {
        return feedback;
    }

    public void setFeedback(CustomerFeedback feedback) {
        this.feedback = feedback;
    }

    @Override
    public int compareTo(Token other) {
        if (other == null) return 1;

        // Dynamic effective priority comparison with anti-starvation
        int scoreComparison = Double.compare(this.getEffectivePriorityScore(), other.getEffectivePriorityScore());
        if (scoreComparison != 0) {
            return scoreComparison;
        }

        // Secondary FIFO tie-breaker
        return Integer.compare(this.sequenceNumber, other.sequenceNumber);
    }

    @Override
    public String toString() {
        return String.format("Token[%s | %s | %s | EffectiveScore: %.2f | Status: %s]",
                formattedTokenId, customer.getName(), serviceType.getServiceName(),
                getEffectivePriorityScore(), status);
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
