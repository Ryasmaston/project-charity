package com.example.project_charity.service;

import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.PreferenceType;
import com.example.project_charity.model.UserCategoryPreference;
import com.example.project_charity.repository.UserCategoryPreferenceRepository;
import com.example.project_charity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CategoryPreferenceService {

    private final UserCategoryPreferenceRepository preferenceRepository;
    private final OperatingAreaCatalog areaCatalog;
    private final UserRepository userRepository;

    // The user's choices. Stored codes or areas the app no longer knows are skipped.
    @Transactional(readOnly = true)
    public UserPreferences preferencesFor(Long userId) {
        Set<CharityCategory> what = EnumSet.noneOf(CharityCategory.class);
        Set<CharityBeneficiary> who = EnumSet.noneOf(CharityBeneficiary.class);
        Set<String> where = new HashSet<>();
        for (UserCategoryPreference p : preferenceRepository.findByUserId(userId)) {
            switch (p.getPreferenceType()) {
                case WHAT -> CharityCategory.fromCode(p.getValue()).ifPresent(what::add);
                case WHO -> CharityBeneficiary.fromCode(p.getValue()).ifPresent(who::add);
                case WHERE -> {
                    if (areaCatalog.isKnown(p.getValue())) where.add(p.getValue());
                }
            }
        }
        return new UserPreferences(what, who, where);
    }

    // Replaces all of the user's choices (empty collections clear them).
    // Throws IllegalArgumentException, saving nothing, if an area isn't a known region or local authority.
    @Transactional
    public UserPreferences setPreferences(Long userId, Collection<CharityCategory> what,
                                          Collection<CharityBeneficiary> who, Collection<String> where) {
        Set<String> areas = new LinkedHashSet<>(where);
        for (String area : areas) {
            if (!areaCatalog.isKnown(area)) {
                throw new IllegalArgumentException("Unknown area: " + area);
            }
        }
        Set<CharityCategory> categories = what.isEmpty() ? EnumSet.noneOf(CharityCategory.class) : EnumSet.copyOf(what);
        Set<CharityBeneficiary> beneficiaries = who.isEmpty() ? EnumSet.noneOf(CharityBeneficiary.class) : EnumSet.copyOf(who);

        List<UserCategoryPreference> rows = new ArrayList<>();
        categories.forEach(c -> rows.add(new UserCategoryPreference(userId, PreferenceType.WHAT, c.getCode())));
        beneficiaries.forEach(b -> rows.add(new UserCategoryPreference(userId, PreferenceType.WHO, b.getCode())));
        areas.forEach(a -> rows.add(new UserCategoryPreference(userId, PreferenceType.WHERE, a)));

        preferenceRepository.deleteByUserId(userId);
        preferenceRepository.saveAll(rows);
        if (!rows.isEmpty()) {
            userRepository.recordMilestone(userId, Milestone.CHOSE_CAUSES.name());   // a Getting started step
        }
        return new UserPreferences(categories, beneficiaries, areas);
    }
}
