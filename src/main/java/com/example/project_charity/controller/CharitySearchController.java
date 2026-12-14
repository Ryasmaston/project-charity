package com.example.project_charity.controller;

import com.example.project_charity.model.CharityNames;
import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.service.CharityProfileService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Charity name search for the nav bar's search box (static/js/nav-search.js)
@RestController
public class CharitySearchController {

    private final CharityProfileService charityProfileService;

    public CharitySearchController(CharityProfileService charityProfileService) {
        this.charityProfileService = charityProfileService;
    }

    public record Result(long registeredNumber, String name) {}

    @GetMapping("/api/charities/search")
    public List<Result> search(@RequestParam(name = "q", required = false) String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        return charityProfileService.searchClassic(query).stream()
                .map(r -> new Result(r.registeredNumber(), CharityNames.display(r.name())))
                .toList();
    }

    @ExceptionHandler(CharityCommissionUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public void charityDataUnavailable() {
    }
}
