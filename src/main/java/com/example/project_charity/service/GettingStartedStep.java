package com.example.project_charity.service;

/**
 * The Getting started steps: doing all four once earns Bronze (GiverTierThresholds). Each is a real action, with
 * where to do it. Making a donation is read from the user's donations; the rest from their milestones.
 */
public enum GettingStartedStep {
    CHOOSE_CAUSES("Choose your causes",
            "Tell us what you care about, so Discover can suggest charities for you.",
            "/profile#causes", Milestone.CHOSE_CAUSES),
    SAVE_CHARITY("Save a charity",
            "Find one you like on Discover and press Save.",
            "/discover", Milestone.SAVED_CHARITY),
    // The home page points this at its saved charity cards once there are any (index.html, donationStepLink)
    MAKE_DONATION("Make a donation",
            "Give any amount, even 1p, to a saved charity or from a charity's page.",
            "/discover", null),
    MAKE_PIE("Make a pie",
            "Split one donation across several charities you choose.",
            "/#pies-section", Milestone.MADE_PIE);

    private final String label;
    private final String description;
    private final String href;
    private final Milestone milestone;

    GettingStartedStep(String label, String description, String href, Milestone milestone) {
        this.label = label;
        this.description = description;
        this.href = href;
        this.milestone = milestone;
    }

    public String getLabel() {
        return label;
    }

    /** One line saying how to do it, shown under the label */
    public String getDescription() {
        return description;
    }

    /** Where the step is done */
    public String getHref() {
        return href;
    }

    /** The milestone that marks it done; null for MAKE_DONATION, which is done once anything has been given */
    public Milestone getMilestone() {
        return milestone;
    }
}
