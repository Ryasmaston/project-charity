package com.example.project_charity.controller;

import com.example.project_charity.service.MarketService;
import com.example.project_charity.service.MarketView;
import com.example.project_charity.service.TrendingCharity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/markets")
public class MarketController {

    static final int MAX_LIMIT = 50;

    private final MarketService marketService;

    public MarketController(MarketService marketService) {
        this.marketService = marketService;
    }

    @GetMapping("/trending")
    public List<TrendingCharity> getTrending(@RequestParam(defaultValue = "popular") String view,
                                             @RequestParam(defaultValue = "10") int limit) {
        MarketView marketView = MarketView.parse(view)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown view: use popular or rising"));
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_LIMIT);
        }
        return switch (marketView) {
            case POPULAR -> marketService.getPopular(limit);
            case RISING -> marketService.getRising(limit);
        };
    }
}
