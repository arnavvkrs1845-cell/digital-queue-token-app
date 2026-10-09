package com.queueapp.model;

/**
 * Service categories available at the counters, each with a base service duration in minutes.
 */
public enum ServiceType {
    QUICK_CASH("Quick Cash / Deposit", 3, "QC"),
    ACCOUNT_SERVICES("Account Opening & Updates", 8, "AC"),
    LOAN_CONSULTATION("Loan & Investment Advisory", 15, "LN"),
    GENERAL_INQUIRY("General Inquiry / Support", 5, "GI");

    private final String serviceName;
    private final int baseDurationMinutes;
    private final String codePrefix;

    ServiceType(String serviceName, int baseDurationMinutes, String codePrefix) {
        this.serviceName = serviceName;
        this.baseDurationMinutes = baseDurationMinutes;
        this.codePrefix = codePrefix;
    }

    public String getServiceName() {
        return serviceName;
    }

    public int getBaseDurationMinutes() {
        return baseDurationMinutes;
    }

    public String getCodePrefix() {
        return codePrefix;
    }

    @Override
    public String toString() {
        return serviceName + " (~" + baseDurationMinutes + " mins)";
    }
}
