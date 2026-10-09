package com.queueapp.model;

/**
 * Concrete Customer representing standard retail/general customers.
 */
public class RegularCustomer extends Customer {

    public RegularCustomer(String customerId, String name) {
        super(customerId, name, PriorityLevel.REGULAR);
    }

    @Override
    public int calculateEstimatedServiceMinutes(ServiceType serviceType) {
        // Standard baseline duration
        return serviceType.getBaseDurationMinutes();
    }

    @Override
    public String getCustomerProfileSummary() {
        return "Regular Customer: Standard FIFO handling at general service desks.";
    }
}
