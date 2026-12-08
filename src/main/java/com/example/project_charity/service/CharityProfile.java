package com.example.project_charity.service;

import java.util.List;

/** Everything the charity page template shows, already tidied up. Blank fields are null. */
public record CharityProfile(
        long registeredNumber,
        String name,
        String activities,
        String address,
        String phone,
        String email,
        String website,
        List<String> whatItDoes,
        List<String> whoItHelps,
        List<String> howItHelps) {
}
