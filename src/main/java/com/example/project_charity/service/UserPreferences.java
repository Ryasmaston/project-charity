package com.example.project_charity.service;

import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;

import java.util.Set;

// Everything a user has said they care about: what charities do, who they help and where they work (area names)
public record UserPreferences(Set<CharityCategory> what, Set<CharityBeneficiary> who, Set<String> where) {

    public UserPreferences {
        what = Set.copyOf(what);
        who = Set.copyOf(who);
        where = Set.copyOf(where);
    }

    public static UserPreferences none() {
        return new UserPreferences(Set.of(), Set.of(), Set.of());
    }
}
