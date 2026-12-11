package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieSlice;
import com.example.project_charity.model.PieVisibility;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.DuplicatePieNameException;
import com.example.project_charity.service.InsufficientFundsException;
import com.example.project_charity.service.InvalidPieException;
import com.example.project_charity.service.PieNotFoundException;
import com.example.project_charity.service.PieService;
import com.example.project_charity.service.PieSliceRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PieController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class PieControllerWebTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PieService pieService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);
    private Charity oxfam;
    private Charity shelter;

    private static final String PIE_BODY = """
            {"name": "Monthly", "slices": [{"charityId": 10, "percentage": 60}, {"charityId": 20, "percentage": 40}]}
            """;

    @BeforeEach
    void setUp() {
        oxfam = new Charity("auth0|oxfam", "Oxfam", 0);
        oxfam.setId(10L);
        shelter = new Charity("auth0|shelter", "Shelter", 0);
        shelter.setId(20L);
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
    }

    private static OidcLoginRequestPostProcessor asAlice() {
        return oidcLogin()
                .idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
    }

    private static OidcLoginRequestPostProcessor asPendingAccount() {
        return oidcLogin()
                .idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_PENDING));
    }

    @Test
    void createPieReturns201WithSlicesAndNoAuth0Ids() throws Exception {
        when(pieService.createPie(1L, "Monthly", List.of(
                new PieSliceRequest(10L, 60), new PieSliceRequest(20L, 40)), null, null))
                .thenReturn(monthlyPie());
        when(pieService.copyCounts(any())).thenReturn(Map.of(5L, 3L));

        mvc.perform(post("/api/users/me/pies").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON).content(PIE_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.name").value("Monthly"))
                .andExpect(jsonPath("$.slices[0].charityName").value("Oxfam"))
                .andExpect(jsonPath("$.slices[0].percentage").value(60))
                .andExpect(jsonPath("$.slices[1].charityId").value(20))
                .andExpect(jsonPath("$.visibility").value("PRIVATE"))
                .andExpect(jsonPath("$.copyCount").value(3))
                .andExpect(jsonPath("$..auth0Id").doesNotExist());
    }

    @Test
    void createPiePassesVisibilityAndTheCopiedPieToTheService() throws Exception {
        when(pieService.createPie(anyLong(), anyString(), any(), any(), any())).thenReturn(monthlyPie());

        mvc.perform(post("/api/users/me/pies").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name": "Monthly", "slices": [{"charityId": 10, "percentage": 100}],
                                 "visibility": "PUBLIC", "copiedFromPieId": 7}
                                """))
                .andExpect(status().isCreated());

        verify(pieService).createPie(1L, "Monthly", List.of(new PieSliceRequest(10L, 100)), PieVisibility.PUBLIC, 7L);
    }

    @Test
    void copyingAPieThatIsNotPublicReturns404() throws Exception {
        when(pieService.createPie(anyLong(), anyString(), any(), any(), any()))
                .thenThrow(new PieNotFoundException("Pie not found: 7"));

        mvc.perform(post("/api/users/me/pies").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Copy\", \"slices\": [{\"charityId\": 10, \"percentage\": 100}], \"copiedFromPieId\": 7}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void anUnknownVisibilityReturns400() throws Exception {
        mvc.perform(post("/api/users/me/pies").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Monthly\", \"slices\": [{\"charityId\": 10, \"percentage\": 100}], \"visibility\": \"EVERYONE\"}"))
                .andExpect(status().isBadRequest());

        verify(pieService, never()).createPie(anyLong(), anyString(), any(), any(), any());
    }

    @Test
    void createPieWithInvalidBodyReturns400() throws Exception {
        for (String body : List.of(
                "{\"slices\": [{\"charityId\": 10, \"percentage\": 100}]}",
                "{\"name\": \"\", \"slices\": [{\"charityId\": 10, \"percentage\": 100}]}",
                "{\"name\": \"Monthly\", \"slices\": []}",
                "{\"name\": \"Monthly\", \"slices\": [{\"charityId\": 10, \"percentage\": 101}]}",
                "{\"name\": \"Monthly\", \"slices\": [{\"percentage\": 100}]}")) {
            mvc.perform(post("/api/users/me/pies").with(asAlice())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }

        verify(pieService, never()).createPie(anyLong(), anyString(), any(), any(), any());
    }

    @Test
    void createPieThatBreaksTheRulesReturns400WithMessage() throws Exception {
        when(pieService.createPie(anyLong(), anyString(), any(), any(), any()))
                .thenThrow(new InvalidPieException("Slices must add up to 100%, not 90%"));

        mvc.perform(post("/api/users/me/pies").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON).content(PIE_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Slices must add up to 100%, not 90%"));
    }

    @Test
    void createPieWithADuplicateNameReturns409() throws Exception {
        when(pieService.createPie(anyLong(), anyString(), any(), any(), any()))
                .thenThrow(new DuplicatePieNameException("You already have a pie called Monthly"));

        mvc.perform(post("/api/users/me/pies").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON).content(PIE_BODY))
                .andExpect(status().isConflict());
    }

    @Test
    void getMyPiesListsThem() throws Exception {
        when(pieService.piesFor(1L)).thenReturn(List.of(monthlyPie()));

        mvc.perform(get("/api/users/me/pies").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Monthly"))
                .andExpect(jsonPath("$[0].slices.length()").value(2));
    }

    @Test
    void someoneElsesPieReturns404() throws Exception {
        when(pieService.getPie(1L, 7L)).thenThrow(new PieNotFoundException("Pie not found: 7"));

        mvc.perform(get("/api/users/me/pies/7").with(asAlice()))
                .andExpect(status().isNotFound());
    }

    @Test
    void updatePieReturns200() throws Exception {
        when(pieService.updatePie(anyLong(), anyLong(), anyString(), any(), any())).thenReturn(monthlyPie());

        mvc.perform(put("/api/users/me/pies/5").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON).content(PIE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Monthly"));

        // No visibility in the body: the service keeps the pie's current one
        verify(pieService).updatePie(1L, 5L, "Monthly", List.of(
                new PieSliceRequest(10L, 60), new PieSliceRequest(20L, 40)), null);
    }

    @Test
    void deletePieReturns204() throws Exception {
        mvc.perform(delete("/api/users/me/pies/5").with(asAlice()))
                .andExpect(status().isNoContent());

        verify(pieService).deletePie(1L, 5L);
    }

    @Test
    void donateViaPieReturnsEachCharitysShare() throws Exception {
        User aliceAfter = new User(1L, "auth0|alice", "alice", "alice@example.com", 900);
        when(pieService.donateViaPie(1L, 5L, 100)).thenReturn(List.of(
                new Transaction(aliceAfter, oxfam, 60), new Transaction(aliceAfter, shelter, 40)));

        mvc.perform(post("/api/users/me/pies/5/donations").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amountPence\": 100}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountPence").value(100))
                .andExpect(jsonPath("$.balancePenceRemaining").value(900))
                .andExpect(jsonPath("$.donations[0].charityName").value("Oxfam"))
                .andExpect(jsonPath("$.donations[0].amountPence").value(60))
                .andExpect(jsonPath("$.donations[1].amountPence").value(40))
                .andExpect(jsonPath("$..auth0Id").doesNotExist());
    }

    @Test
    void donateViaPieWithTooFewFundsReturns409() throws Exception {
        when(pieService.donateViaPie(1L, 5L, 5000)).thenThrow(new InsufficientFundsException("Not enough funds"));

        mvc.perform(post("/api/users/me/pies/5/donations").with(asAlice())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amountPence\": 5000}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Not enough funds"));
    }

    @Test
    void donateViaPieWithInvalidAmountReturns400() throws Exception {
        for (String body : List.of("{\"amountPence\": 0}", "{\"amountPence\": -1}", "{\"amountPence\": 10001}", "{}")) {
            mvc.perform(post("/api/users/me/pies/5/donations").with(asAlice())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }

        verify(pieService, never()).donateViaPie(anyLong(), anyLong(), anyInt());
    }

    @Test
    void accountsThatAreNotUsersCannotChangePiesOrDonate() throws Exception {
        mvc.perform(post("/api/users/me/pies").with(asPendingAccount())
                        .contentType(MediaType.APPLICATION_JSON).content(PIE_BODY))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/users/me/pies/5").with(asPendingAccount())
                        .contentType(MediaType.APPLICATION_JSON).content(PIE_BODY))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/users/me/pies/5").with(asPendingAccount()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/users/me/pies/5/donations").with(asPendingAccount())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amountPence\": 100}"))
                .andExpect(status().isForbidden());

        verify(pieService, never()).donateViaPie(anyLong(), anyLong(), anyInt());
    }

    private Pie monthlyPie() {
        Pie pie = new Pie();
        pie.setId(5L);
        pie.setUser(alice);
        pie.setName("Monthly");
        pie.setCreatedAt(Instant.parse("2026-12-08T10:00:00Z"));
        pie.getSlices().add(new PieSlice(pie, oxfam, 60));
        pie.getSlices().add(new PieSlice(pie, shelter, 40));
        return pie;
    }
}
