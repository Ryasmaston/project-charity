package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.service.CharityProfileService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.OptionalLong;

@Controller
public class CharitiesPageController {

    private final CharityRepository charityRepository;
    private final CharityProfileService charityProfileService;

    public CharitiesPageController(CharityRepository charityRepository, CharityProfileService charityProfileService) {
        this.charityRepository = charityRepository;
        this.charityProfileService = charityProfileService;
    }

    static final String NO_RANDOM_CHARITY = "We couldn't pick a random charity just now. Please try again shortly.";

    // The "random charity" button on the home page: any classic charity on the register, with or without an account here
    @GetMapping("/charities/random")
    public String randomCharity(RedirectAttributes redirect) {
        OptionalLong number = charityProfileService.randomClassicCharity();
        if (number.isEmpty()) {
            redirect.addFlashAttribute("message", NO_RANDOM_CHARITY);
            return "redirect:/";
        }
        return "redirect:/charities/" + number.getAsLong();
    }

    @GetMapping("/charities/{registeredNumber:\\d+}")
    public String showCharity(@PathVariable long registeredNumber, Model model) {
        model.addAttribute("charity", charityProfileService.findClassicCharity(registeredNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        // Set when the charity has joined Project Charity, so users can schedule donations to it
        model.addAttribute("platformCharityId", charityRepository.findByCharityNumber(registeredNumber)
                .map(Charity::getId).orElse(null));
        return "charities/show";
    }

    @ExceptionHandler(CharityCommissionUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public String charityDataUnavailable() {
        return "charities/unavailable";
    }
}
