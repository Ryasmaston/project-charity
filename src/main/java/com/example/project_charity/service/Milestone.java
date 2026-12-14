package com.example.project_charity.service;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * Something a user has done at least once (table user_milestones), for the giver tiers. Recorded the first time it
 * happens, through UserRepository.recordMilestone, and never removed: unsaving, deleting a pie or a schedule, or
 * clearing your causes doesn't take it away. Making a donation isn't one, because donations are never deleted.
 */
public enum Milestone {
    CHOSE_CAUSES,
    SAVED_CHARITY,
    MADE_PIE,
    SET_UP_SCHEDULE;

    /** The stored names as milestones, skipping any this version of the app doesn't know */
    public static Set<Milestone> fromNames(Collection<String> names) {
        Set<Milestone> milestones = EnumSet.noneOf(Milestone.class);
        for (String name : names) {
            for (Milestone m : values()) {
                if (m.name().equals(name)) milestones.add(m);
            }
        }
        return milestones;
    }
}
