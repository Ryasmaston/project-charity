package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.service.CharityProfileService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class CharitiesPageController {

    private final CharityRepository charityRepository;
    private final CharityProfileService charityProfileService;

    public CharitiesPageController(CharityRepository charityRepository, CharityProfileService charityProfileService) {
        this.charityRepository = charityRepository;
        this.charityProfileService = charityProfileService;
    }

    @GetMapping("/charities")
    public String listCharities(@RequestParam(name = "q", required = false) String query, Model model) {
        model.addAttribute("charities", charityRepository.findAll());
        if (query != null && !query.isBlank()) {
            model.addAttribute("q", query.trim());
            model.addAttribute("searchResults", charityProfileService.searchClassic(query));
        }
        return "charities/charities";
    }

    @GetMapping("/charities/{registeredNumber:\\d+}")
    public String showCharity(@PathVariable long registeredNumber, Model model) {
        model.addAttribute("charity", charityProfileService.findClassicCharity(registeredNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        return "charities/show";
    }

    @ExceptionHandler(CharityCommissionUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public String charityDataUnavailable() {
        return "charities/unavailable";
    }
}
