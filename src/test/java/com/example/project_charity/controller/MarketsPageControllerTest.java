package com.example.project_charity.controller;

import com.example.project_charity.service.MarketService;
import com.example.project_charity.service.TrendingCharity;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MarketsPageController.class)
@AutoConfigureMockMvc(addFilters = false)
public class MarketsPageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MarketService marketService;

    // Needed by NavModelAdvice (the shared header's balance badge), which every @WebMvcTest loads
    @MockitoBean
    private UserRepository userRepository;

    private static final TrendingCharity BEES = new TrendingCharity(1, 7L, "Save the Bees", 120, 80, 4, 42.0);
    private static final TrendingCharity OCEAN = new TrendingCharity(2, 9L, "Ocean Cleanup", 60, 0, 2, null);
    private static final TrendingCharity SHELTER = new TrendingCharity(3, 4L, "Shelter", 30, 40, 2, -25.0);

    @Test
    public void testMarketsPageRendersPopularList() throws Exception {
        List<TrendingCharity> popular = List.of(BEES, OCEAN, SHELTER);
        when(marketService.getPopular(10)).thenReturn(popular);

        mockMvc.perform(get("/markets"))
                .andExpect(status().isOk())
                .andExpect(view().name("markets/index"))
                .andExpect(model().attribute("charities", popular))
                .andExpect(model().attribute("view", "popular"))
                .andExpect(content().string(containsString("Save the Bees")))
                .andExpect(content().string(containsString("Ocean Cleanup")))
                .andExpect(content().string(containsString("+42.0%")))
                .andExpect(content().string(containsString("-25.0%")));
    }

    @Test
    public void testMarketsPageRisingTab() throws Exception {
        List<TrendingCharity> rising = List.of(BEES);
        when(marketService.getRising(10)).thenReturn(rising);

        mockMvc.perform(get("/markets").param("view", "rising"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("charities", rising))
                .andExpect(model().attribute("view", "rising"));

        verify(marketService, never()).getPopular(anyInt());
    }

    @Test
    public void testMarketsPageUnknownViewFallsBackToPopular() throws Exception {
        when(marketService.getPopular(10)).thenReturn(List.of(BEES));

        mockMvc.perform(get("/markets").param("view", "bogus"))
                .andExpect(status().isOk())
                .andExpect(view().name("markets/index"))
                .andExpect(model().attribute("view", "popular"));

        verify(marketService).getPopular(10);
    }

    @Test
    public void testMarketsPageFormatsLargePercentagesWithThousandsSeparator() throws Exception {
        TrendingCharity rocket = new TrendingCharity(1, 5L, "Rocket Fund", 2469, 200, 12, 1234.5);
        when(marketService.getRising(10)).thenReturn(List.of(rocket));

        mockMvc.perform(get("/markets").param("view", "rising"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("+1,234.5%")));
    }

    @Test
    public void testMarketsPageShowsMessageWhenEmpty() throws Exception {
        when(marketService.getPopular(10)).thenReturn(List.of());

        mockMvc.perform(get("/markets"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No donations to show here yet")));
    }

    @Test
    public void testMarketsPageHasTabsAndActiveMarketsLink() throws Exception {
        when(marketService.getPopular(10)).thenReturn(List.of(BEES));

        mockMvc.perform(get("/markets"))
                .andExpect(content().string(containsString("href=\"/markets?view=popular\"")))
                .andExpect(content().string(containsString("href=\"/markets?view=rising\"")))
                .andExpect(content().string(containsString("aria-current=\"page\"")))
                .andExpect(content().string(not(containsString("profit"))))
                .andExpect(content().string(not(containsString("returns"))));
    }
}
