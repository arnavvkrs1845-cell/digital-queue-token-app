package com.queueapp.model;

/**
 * Concrete Customer representing Senior Citizens / Special Assistance customers.
 * Enjoys higher priority over regular customers and extra time buffer for assistance.
 */
public class SeniorCustomer extends Customer {
    private final int age;

    public SeniorCustomer(String customerId, String name, int age) {
        super(customerId, name, PriorityLevel.SENIOR);
        if (age < 60) {
            throw new IllegalArgumentException("Senior citizen category is applicable for age 60 and above. Provided: " + age);
        }
        this.age = age;
    }

    public int getAge() {
        return age;
    }

    @Override
    public int calculateEstimatedServiceMinutes(ServiceType serviceType) {
        // Additional 2 minutes allocated for assisted form filling & consultation comfort
        return serviceType.getBaseDurationMinutes() + 2;
    }

    @Override
    public String getCustomerProfileSummary() {
        return "Senior Citizen Customer (Age: " + age + "): Expedited Priority Desk Access.";
    }
}
