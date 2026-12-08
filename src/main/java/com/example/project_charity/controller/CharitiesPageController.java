package com.example.project_charity.controller;

import com.example.project_charity.repository.CharityRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class CharitiesPageController {

    private final CharityRepository charityRepository;

    public CharitiesPageController(CharityRepository charityRepository) {
        this.charityRepository = charityRepository;
    }

    @GetMapping("/charities")
    public String listCharities(Model model) {
        model.addAttribute("charities", charityRepository.findAll());
        return "charities/charities";
    }
}