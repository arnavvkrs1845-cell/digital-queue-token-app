package com.queueapp.model;

/**
 * Concrete Customer representing Premium / VIP Banking / Executive tier customers.
 * Enjoys highest priority dispatch and dedicated rapid processing.
 */
public class VIPCustomer extends Customer {
    private final String membershipTier; // e.g., Platinum, Gold

    public VIPCustomer(String customerId, String name, String membershipTier) {
        super(customerId, name, PriorityLevel.VIP);
        this.membershipTier = (membershipTier != null && !membershipTier.trim().isEmpty()) 
                ? membershipTier.trim() : "Gold VIP";
    }

    public String getMembershipTier() {
        return membershipTier;
    }

    @Override
    public int calculateEstimatedServiceMinutes(ServiceType serviceType) {
        // VIPs get dedicated relationship managers and pre-authorized rapid clearance (min 2 mins)
        return Math.max(2, serviceType.getBaseDurationMinutes() - 2);
    }

    @Override
    public String getCustomerProfileSummary() {
        return "VIP Customer (" + membershipTier + "): Highest queue priority & dedicated fast-track handling.";
    }
}
