package com.example.project_charity.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

// The home page. Its content is loaded by its own JS; this mapping exists so the shared header
// gets its model (see NavModelAdvice), which Spring's built-in welcome page wouldn't give it.
@Controller
public class HomePageController {

    @GetMapping("/")
    public String home() {
        return "index";
    }
}
