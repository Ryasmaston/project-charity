package com.example.project_charity.market;

/** The trust checks the checklist shows. Which ones are in use is MarketIndexThresholds.trust.checksInUse. */
public enum TrustCheck {
    FILES_ON_TIME("Files on time"),
    KEY_POLICIES("Key policies"),
    ESTABLISHED("Established"),
    GIFT_AID("Gift Aid"),
    STABLE_INCOME("Stable income"),
    IN_GOOD_STANDING("In good standing");

    private final String label;

    TrustCheck(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
