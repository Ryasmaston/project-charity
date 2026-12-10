package com.example.project_charity.market;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.model.OperatingArea.Kind;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MarketDataController.class)
@Import({SecurityConfig.class, MarketDataControllerTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class MarketDataControllerTest {

    // Same as UserControllerWebTest.TestOAuthConfig, which is package-private to the controller package
    @TestConfiguration
    static class TestOAuthConfig {
        @Bean
        ClientRegistrationRepository clientRegistrationRepository() {
            return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("okta")
                    .clientId("test-client-id")
                    .clientSecret("test-client-secret")
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                    .scope("openid", "profile", "email")
                    .authorizationUri("https://test.auth0.example/authorize")
                    .tokenUri("https://test.auth0.example/oauth/token")
                    .jwkSetUri("https://test.auth0.example/.well-known/jwks.json")
                    .userNameAttributeName("sub")
                    .build());
        }
    }

    private static final OperatingArea LEEDS = new OperatingArea("Leeds City", Kind.LOCAL_AUTHORITY, "England");
    private static final OperatingArea KENYA = new OperatingArea("Kenya", Kind.COUNTRY, "Africa");

    private static final CharityMarketSummary BEES = new CharityMarketSummary(1001L, "SAVE THE BEES", "100k-250k",
            115_000L, 99_000L, new BigDecimal("15.0"), List.of(CharityCategory.ANIMALS),
            List.of(CharityBeneficiary.CHILDREN), List.of(LEEDS), true, true, false, Instant.parse("2026-12-10T04:30:00Z"),
            List.of(new TrustCheckResult(TrustCheck.GIFT_AID, true)));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MarketDataService service;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    @MockitoBean
    private UserRepository userRepository;

    @BeforeEach
    void knownAreas() {
        when(service.area("Leeds City")).thenReturn(Optional.of(LEEDS));
        when(service.area("Kenya")).thenReturn(Optional.of(KENYA));
    }

    private MarketFilter searchedWith() {
        ArgumentCaptor<MarketFilter> filter = ArgumentCaptor.forClass(MarketFilter.class);
        verify(service).search(filter.capture());
        return filter.getValue();
    }

    @Test
    void noParamsUseTheDefaultFilter() throws Exception {
        when(service.search(any())).thenReturn(List.of(BEES));

        mockMvc.perform(get("/api/markets/charities").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].registeredNumber").value(1001))
                .andExpect(jsonPath("$[0].name").value("SAVE THE BEES"))
                .andExpect(jsonPath("$[0].incomeBand").value("100k-250k"))
                .andExpect(jsonPath("$[0].latestIncome").value(115000))
                .andExpect(jsonPath("$[0].incomeChangePct").value(15.0))
                .andExpect(jsonPath("$[0].categories[0]").value("ANIMALS"))
                .andExpect(jsonPath("$[0].beneficiaries[0]").value("CHILDREN"))
                .andExpect(jsonPath("$[0].areas[0].name").value("Leeds City"))
                .andExpect(jsonPath("$[0].classic").value(true))
                .andExpect(jsonPath("$[0].inGoodStanding").value(true))
                .andExpect(jsonPath("$[0].onOurApp").value(false));

        assertThat(searchedWith()).isEqualTo(MarketFilter.builder().build());
    }

    @Test
    void allParamsMapToTheFilter() throws Exception {
        mockMvc.perform(get("/api/markets/charities").with(oidcLogin())
                        .param("category", "ANIMALS", "environment")
                        .param("beneficiary", "CHILDREN")
                        .param("area", "Leeds City", "Kenya")
                        .param("minIncome", "1000")
                        .param("maxIncome", "50000")
                        .param("classicOnly", "false")
                        .param("inGoodStandingOnly", "false")
                        .param("onAppOnly", "true")
                        .param("sort", "income_change")
                        .param("limit", "200"))
                .andExpect(status().isOk());

        assertThat(searchedWith()).isEqualTo(new MarketFilter(
                Set.of(CharityCategory.ANIMALS, CharityCategory.ENVIRONMENT), Set.of(CharityBeneficiary.CHILDREN),
                Set.of(LEEDS, KENYA), 1000L, 50_000L, false, false, true, MarketSort.INCOME_CHANGE, 200));
    }

    @Test
    void unknownCategoryIs400() throws Exception {
        assertBadRequest("category", "PROFIT");
    }

    @Test
    void unknownBeneficiaryIs400() throws Exception {
        assertBadRequest("beneficiary", "SHAREHOLDERS");
    }

    @Test
    void unknownAreaIs400() throws Exception {
        assertBadRequest("area", "Atlantis");
    }

    @Test
    void unknownSortIs400() throws Exception {
        assertBadRequest("sort", "price");
    }

    @Test
    void limitOutOfRangeIs400() throws Exception {
        assertBadRequest("limit", "0");
        assertBadRequest("limit", "201");
    }

    @Test
    void nonNumericOrNegativeIncomeIs400() throws Exception {
        assertBadRequest("minIncome", "lots");
        assertBadRequest("minIncome", "-1");
        assertBadRequest("maxIncome", "-5");
    }

    @Test
    void minIncomeAboveMaxIncomeIs400() throws Exception {
        mockMvc.perform(get("/api/markets/charities").with(oidcLogin())
                        .param("minIncome", "5000").param("maxIncome", "100"))
                .andExpect(status().isBadRequest());

        verify(service, never()).search(any());
    }

    @Test
    void nonBooleanFlagIs400() throws Exception {
        assertBadRequest("classicOnly", "maybe");
        assertBadRequest("inGoodStandingOnly", "maybe");
    }

    @Test
    void findsOneCharityByRegisteredNumber() throws Exception {
        when(service.findByRegisteredNumber(1001L)).thenReturn(Optional.of(BEES));

        mockMvc.perform(get("/api/markets/charities/1001").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("SAVE THE BEES"));
    }

    @Test
    void unknownRegisteredNumberIs404() throws Exception {
        when(service.findByRegisteredNumber(42L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/markets/charities/42").with(oidcLogin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void nonNumericRegisteredNumberIs400() throws Exception {
        mockMvc.perform(get("/api/markets/charities/oxfam").with(oidcLogin()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loggedOutUsersAreRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/api/markets/charities"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/api/markets/charities/1001"))
                .andExpect(status().is3xxRedirection());
    }

    private void assertBadRequest(String param, String value) throws Exception {
        mockMvc.perform(get("/api/markets/charities").with(oidcLogin()).param(param, value))
                .andExpect(status().isBadRequest());

        verify(service, never()).search(any());
    }
}
