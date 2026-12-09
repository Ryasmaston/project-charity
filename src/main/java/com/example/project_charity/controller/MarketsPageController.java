package com.example.project_charity.controller;

import com.example.project_charity.service.MarketService;
import com.example.project_charity.service.MarketView;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class MarketsPageController {

    static final int PAGE_LIMIT = 10;

    private final MarketService marketService;

    public MarketsPageController(MarketService marketService) {
        this.marketService = marketService;
    }

    // An unknown ?view= (e.g. edited in the address bar) shows Popular rather than an error page.
    @GetMapping("/markets")
    public String markets(@RequestParam(required = false) String view, Model model) {
        MarketView marketView = MarketView.parse(view).orElse(MarketView.POPULAR);
        model.addAttribute("view", marketView.param());
        model.addAttribute("charities", switch (marketView) {
            case POPULAR -> marketService.getPopular(PAGE_LIMIT);
            case RISING -> marketService.getRising(PAGE_LIMIT);
        });
        return "markets/index";
    }
}
