package com.example.project_charity.service;

import com.example.project_charity.model.ScheduleTargetType;

import java.util.Locale;
import java.util.Optional;

// One choice in the "Pay into" list of the new schedule form. value is e.g. "pie:5" or "charity:3",
// the same form the Schedule buttons use in /profile?schedule=pie:5.
public record ScheduleTargetOption(String value, String label, String group, boolean disabled) {

    public static final String PIES = "Your pies";
    public static final String CHARITIES = "Charities";

    public static String value(ScheduleTargetType type, Long id) {
        return type.name().toLowerCase(Locale.ROOT) + ":" + id;
    }

    // "pie:5" -> (PIE, 5). Empty for anything else.
    public static Optional<Target> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String[] parts = value.split(":", 2);
        if (parts.length != 2 || !parts[1].matches("\\d{1,18}")) {
            return Optional.empty();
        }
        ScheduleTargetType type = switch (parts[0]) {
            case "pie" -> ScheduleTargetType.PIE;
            case "charity" -> ScheduleTargetType.CHARITY;
            default -> null;
        };
        return type == null ? Optional.empty() : Optional.of(new Target(type, Long.parseLong(parts[1])));
    }

    public record Target(ScheduleTargetType type, Long id) {
    }
}
