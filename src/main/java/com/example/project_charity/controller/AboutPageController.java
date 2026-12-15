package com.example.project_charity.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

// The About page: what Slice is, how to use it and who built it. The copy is all in templates/about.html.
@Controller
public class AboutPageController {

    @GetMapping("/about")
    public String about() {
        return "about";
    }
}
