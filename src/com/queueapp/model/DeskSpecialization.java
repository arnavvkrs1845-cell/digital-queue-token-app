package com.queueapp.model;

/**
 * Specializations for Service Counters (Smart Routing & Skill-Based Dispatch).
 */
public enum DeskSpecialization {
    EXPRESS_CASH("Express Cash & Deposits", ServiceType.QUICK_CASH),
    SENIOR_ASSISTED_CARE("Senior & Assisted Care Desk", ServiceType.ACCOUNT_SERVICES),
    WEALTH_AND_LOAN_ADVISORY("Wealth, VIP & Loan Advisory", ServiceType.LOAN_CONSULTATION),
    GENERAL_SERVICES("General Service Desk", ServiceType.GENERAL_INQUIRY);

    private final String displayName;
    private final ServiceType primaryService;

    DeskSpecialization(String displayName, ServiceType primaryService) {
        this.displayName = displayName;
        this.primaryService = primaryService;
    }

    public String getDisplayName() {
        return displayName;
    }

    public ServiceType getPrimaryService() {
        return primaryService;
    }
}
