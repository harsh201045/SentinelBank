package com.sentinelbank.compliance.check;

/** What the daily check looks for. The explanation is printed in the report. */
public enum Rule {

    SEPARATION_OF_DUTIES("HIGH", "One person has two roles that together would allow fraud without anyone noticing."),
    ROLE_WITHOUT_APPROVAL("HIGH", "A role was given directly in Keycloak, not through an approved access request."),
    EXCESS_ACCESS("MEDIUM", "One person has more roles than one job normally needs."),
    INACTIVE_USER("MEDIUM", "An account that nobody uses still has access. It should be disabled.");

    private final String severity;
    private final String explanation;

    Rule(String severity, String explanation) {
        this.severity = severity;
        this.explanation = explanation;
    }

    public String severity() {
        return severity;
    }

    public String explanation() {
        return explanation;
    }
}
