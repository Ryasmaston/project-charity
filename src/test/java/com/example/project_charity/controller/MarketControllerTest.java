package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.MarketService;
import com.example.project_charity.service.TrendingCharity;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MarketController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
public class MarketControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MarketService marketService;

    // Needed by NavModelAdvice (the shared header's points badge), which every @WebMvcTest loads
    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    private static final TrendingCharity BEES = new TrendingCharity(1, 7L, "Save the Bees", 120, 80, 4, 50.0);
    private static final TrendingCharity OCEAN = new TrendingCharity(2, 9L, "Ocean Cleanup", 60, 0, 2, null);

    @Test
    public void testDefaultViewIsPopular() throws Exception {
        when(marketService.getPopular(10)).thenReturn(List.of(BEES, OCEAN));

        mockMvc.perform(get("/api/markets/trending").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Save the Bees"));

        verify(marketService).getPopular(10);
        verify(marketService, never()).getRising(anyInt());
    }

    @Test
    public void testRisingViewCallsGetRising() throws Exception {
        when(marketService.getRising(5)).thenReturn(List.of(BEES));

        mockMvc.perform(get("/api/markets/trending").param("view", "rising").param("limit", "5").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].percentChange").value(50.0));

        verify(marketService).getRising(5);
        verify(marketService, never()).getPopular(anyInt());
    }

    @Test
    public void testInvalidViewReturns400() throws Exception {
        mockMvc.perform(get("/api/markets/trending").param("view", "profit").with(oidcLogin()))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(marketService);
    }

    @Test
    public void testLimitBelowOneReturns400() throws Exception {
        mockMvc.perform(get("/api/markets/trending").param("limit", "0").with(oidcLogin()))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(marketService);
    }

    @Test
    public void testLimitAboveFiftyReturns400() throws Exception {
        mockMvc.perform(get("/api/markets/trending").param("limit", "51").with(oidcLogin()))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(marketService);
    }

    @Test
    public void testLimitOfFiftyIsAllowed() throws Exception {
        when(marketService.getPopular(50)).thenReturn(List.of());

        mockMvc.perform(get("/api/markets/trending").param("limit", "50").with(oidcLogin()))
                .andExpect(status().isOk());
    }

    @Test
    public void testJsonHasAllTrendingFields() throws Exception {
        when(marketService.getPopular(10)).thenReturn(List.of(BEES, OCEAN));

        mockMvc.perform(get("/api/markets/trending").with(oidcLogin()))
                .andExpect(jsonPath("$[0].rank").value(1))
                .andExpect(jsonPath("$[0].charityId").value(7))
                .andExpect(jsonPath("$[0].name").value("Save the Bees"))
                .andExpect(jsonPath("$[0].pointsThisWeek").value(120))
                .andExpect(jsonPath("$[0].pointsLastWeek").value(80))
                .andExpect(jsonPath("$[0].donorsThisWeek").value(4))
                .andExpect(jsonPath("$[0].percentChange").value(50.0))
                .andExpect(jsonPath("$[1].percentChange").isEmpty());
    }

    @Test
    public void testUnauthenticatedRequestRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/api/markets/trending"))
                .andExpect(status().is3xxRedirection());
    }
}
