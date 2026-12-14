package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.ScheduleFrequency;
import com.example.project_charity.model.ScheduleRunOutcome;
import com.example.project_charity.model.ScheduleStatus;
import com.example.project_charity.model.ScheduleTargetType;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CategoryPreferenceService;
import com.example.project_charity.service.OperatingAreaCatalog;
import com.example.project_charity.service.SavedCharityService;
import com.example.project_charity.service.ScheduleSummary;
import com.example.project_charity.service.ScheduleTargetOption;
import com.example.project_charity.service.ScheduledDonationService;
import com.example.project_charity.service.UserPreferences;
import com.example.project_charity.service.TransactionService;
import com.example.project_charity.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ProfilePageController.class)
// The real area catalog, so the page is rendered from the real reference list
@Import({SecurityConfig.class, OperatingAreaCatalog.class, ProfilePageControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class ProfilePageControllerWebTest {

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

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AccountRoleResolver roleResolver;
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private TransactionService transactionService;
    @MockitoBean
    private CategoryPreferenceService preferenceService;
    @MockitoBean
    private ScheduledDonationService scheduledDonationService;
    @MockitoBean
    private SavedCharityService savedCharityService;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1500);

    private static OidcLoginRequestPostProcessor asAlice() {
        return oidcLogin()
                .idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
    }

    @BeforeEach
    void setUp() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
    }

    private Transaction donation(long id, String charityName, int amount) {
        Charity charity = new Charity(null, charityName, 0);
        charity.setId(id + 100);
        Transaction t = new Transaction(alice, charity, amount);
        t.setId(id);
        t.setCreatedAt(Instant.parse("2026-12-01T10:15:00Z"));
        return t;
    }

    @Test
    void unauthenticatedRequestRedirectsToLogin() throws Exception {
        mvc.perform(get("/profile"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/oauth2/authorization/okta")));
    }

    @Test
    void charityAccountsCannotSeeTheProfilePage() throws Exception {
        mvc.perform(get("/profile").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY))))
                .andExpect(status().isForbidden());
    }

    // The shared header: Profile is current, and the balance badge links to this page's top-up form
    @Test
    void usesTheSharedHeaderWithTheBalanceBadge() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(new UserPreferences(Set.of(), Set.of(), Set.of()));

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<a href=\"/profile\" class=\"block rounded-md px-3 py-2 font-medium text-stone-900 hover:bg-stone-100\" aria-current=\"page\">Profile</a>")))
                .andExpect(content().string(containsString("<a href=\"/pies\" class=\"text-stone-500 hover:text-stone-900\">Pies</a>")))
                .andExpect(content().string(containsString(">£15.00</span>")))
                .andExpect(content().string(containsString("<section id=\"top-up\"")))
                // Dashboard is only for charity accounts
                .andExpect(content().string(not(containsString("href=\"/dashboard\""))));
    }

    @Test
    void showsBalancePreferencesAndFullHistory() throws Exception {
        UserPreferences saved = new UserPreferences(Set.of(CharityCategory.ANIMALS),
                Set.of(CharityBeneficiary.CHILDREN), Set.of("Throughout London", "Leeds City"));
        when(preferenceService.preferencesFor(1L)).thenReturn(saved);
        when(transactionService.donationsBy(1L)).thenReturn(List.of(
                donation(2L, "Save the Bees", 250), donation(1L, "Shelter", 1200)));

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(view().name("profile/index"))
                .andExpect(model().attribute("balancePence", 1500))
                .andExpect(model().attribute("preferences", saved))
                .andExpect(content().string(containsString("alice@example.com")))
                .andExpect(content().string(containsString(">£15.00<")))
                .andExpect(content().string(containsString("Save the Bees")))
                .andExpect(content().string(containsString("Shelter")))
                .andExpect(content().string(containsString(">£12.00<")))
                .andExpect(content().string(containsString("1 Dec 2026, 10:15")))
                // ticked preference is checked, others aren't
                .andExpect(content().string(matchesPattern("(?s).*value=\"ANIMALS\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"ENVIRONMENT\"\\s+class=\"[^\"]*\">.*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"CHILDREN\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"ELDERLY\"\\s+class=\"[^\"]*\">.*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Throughout London\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Leeds City\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Cardiff\"\\s+class=\"[^\"]*\">.*")))
                .andExpect(content().string(containsString("Elderly / old people")))
                .andExpect(content().string(containsString("Throughout England And Wales")))
                // UK / Global switch, opening on UK because UK areas are saved
                .andExpect(model().attribute("whereScope", "uk"))
                .andExpect(content().string(containsString("data-scope=\"global\"")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Kenya\"\\s+class=\"[^\"]*\">.*")))
                .andExpect(content().string(containsString("North America")));
    }

    @Test
    void opensOnGlobalWhenOnlyCountriesAreSaved() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(
                new UserPreferences(Set.of(), Set.of(), Set.of("Kenya", "Scotland")));
        when(transactionService.donationsBy(1L)).thenReturn(List.of());

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(model().attribute("whereScope", "global"))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Kenya\"\\s+class=\"[^\"]*\" checked=\"checked\".*")));
    }

    @Test
    void opensOnUkWhenUkAreasAndCountriesAreSaved() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(
                new UserPreferences(Set.of(), Set.of(), Set.of("Kenya", "Cardiff")));
        when(transactionService.donationsBy(1L)).thenReturn(List.of());

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(model().attribute("whereScope", "uk"));
    }

    @Test
    void showsEmptyHistoryMessage() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        when(transactionService.donationsBy(1L)).thenReturn(List.of());

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("You haven't donated anything yet.")));
    }

    // ----- Scheduled donations section -----

    private static final ScheduleTargetOption OXFAM = new ScheduleTargetOption("charity:3", "Oxfam", ScheduleTargetOption.CHARITIES, false);
    private static final ScheduleTargetOption MONTHLY_PIE = new ScheduleTargetOption("pie:5", "Monthly giving", ScheduleTargetOption.PIES, false);
    private static final ScheduleTargetOption BROKEN_PIE = new ScheduleTargetOption("pie:9", "Old pie (needs updating)", ScheduleTargetOption.PIES, true);

    private static ScheduleSummary weeklyToOxfam(long id, ScheduleStatus status, String pausedReason) {
        return new ScheduleSummary(id, ScheduleTargetType.CHARITY, "Oxfam", 500, ScheduleFrequency.WEEKLY, 1, null,
                LocalDate.of(2026, 12, 14), status, pausedReason, List.of(
                new ScheduleSummary.Run(LocalDate.of(2026, 12, 7), Instant.parse("2026-12-07T00:05:00Z"), ScheduleRunOutcome.PAID, 500),
                new ScheduleSummary.Run(LocalDate.of(2026, 11, 30), Instant.parse("2026-11-30T00:05:00Z"), ScheduleRunOutcome.SKIPPED_NOT_ENOUGH_POINTS, null)));
    }

    @Test
    void showsSchedulesWithTheirRecentPaymentsAndButtons() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        when(scheduledDonationService.summariesFor(1L)).thenReturn(List.of(weeklyToOxfam(7L, ScheduleStatus.ACTIVE, null)));
        when(scheduledDonationService.targetOptions(1L, null)).thenReturn(List.of(MONTHLY_PIE, OXFAM));
        when(scheduledDonationService.earliestStart()).thenReturn(LocalDate.of(2026, 12, 11));
        when(scheduledDonationService.latestStart()).thenReturn(LocalDate.of(2027, 12, 10));

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Every Monday")))
                .andExpect(content().string(containsString("Mon 14 Dec 2026")))
                .andExpect(content().string(containsString("Skipped: not enough funds")))
                .andExpect(content().string(containsString("action=\"/profile/schedules/7/pay-now\"")))
                .andExpect(content().string(containsString("action=\"/profile/schedules/7/pause\"")))
                .andExpect(content().string(not(containsString("action=\"/profile/schedules/7/resume\""))))
                .andExpect(content().string(containsString("<optgroup label=\"Your pies\">")))
                // the first payment's date picker: tomorrow by default, up to a year ahead
                .andExpect(content().string(containsString("name=\"startOn\" id=\"schedule-start\" type=\"date\"")))
                .andExpect(content().string(containsString("value=\"2026-12-11\" min=\"2026-12-11\" max=\"2027-12-10\"")))
                .andExpect(model().attribute("scheduleTarget", (Object) null));
    }

    @Test
    void pausedScheduleShowsWhyAndAResumeButton() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        when(scheduledDonationService.summariesFor(1L)).thenReturn(List.of(
                weeklyToOxfam(7L, ScheduleStatus.PAUSED, "The charity this paid has left Project Charity.")));

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(content().string(containsString("The charity this paid has left Project Charity.")))
                .andExpect(content().string(containsString("action=\"/profile/schedules/7/resume\"")))
                .andExpect(content().string(not(containsString("action=\"/profile/schedules/7/pay-now\""))));
    }

    // The Schedule buttons on pies and charities link to /profile?schedule=...
    @Test
    void scheduleLinkPicksTheTargetInTheNewScheduleForm() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        when(scheduledDonationService.targetOptions(eq(1L), any())).thenReturn(List.of(MONTHLY_PIE, BROKEN_PIE, OXFAM));

        mvc.perform(get("/profile").param("schedule", "charity:3").with(asAlice()))
                .andExpect(model().attribute("scheduleTarget", "charity:3"))
                // the asked-for charity is passed on so it's in the list even if the user has no link to it yet
                .andExpect(content().string(containsString("<option value=\"charity:3\" selected=\"selected\">Oxfam</option>")))
                .andExpect(content().string(containsString("<option value=\"pie:9\" disabled=\"disabled\">Old pie (needs updating)</option>")));

        // A pie that can't be picked, or something not in the list, isn't preselected
        mvc.perform(get("/profile").param("schedule", "pie:9").with(asAlice()))
                .andExpect(model().attribute("scheduleTarget", (Object) null));
        mvc.perform(get("/profile").param("schedule", "charity:999").with(asAlice()))
                .andExpect(model().attribute("scheduleTarget", (Object) null));

        verify(scheduledDonationService).targetOptions(1L, 3L);
        verify(scheduledDonationService).targetOptions(1L, 999L);
    }

    @Test
    void newScheduleFormIsReplacedByANoteAtTheLimit() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        List<ScheduleSummary> full = java.util.stream.LongStream.rangeClosed(1, ScheduledDonationService.MAX_ACTIVE_SCHEDULES)
                .mapToObj(id -> weeklyToOxfam(id, ScheduleStatus.ACTIVE, null)).toList();
        when(scheduledDonationService.summariesFor(1L)).thenReturn(full);

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(content().string(containsString("the most you can have")))
                .andExpect(content().string(not(containsString("id=\"schedule-form\""))));
    }

    @Test
    void unknownLocalUserIs404() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.empty());

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isNotFound());
    }

    @Test
    void savesChosenCategories() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice())
                        .param("categories", "ANIMALS", "HEALTH")
                        .param("beneficiaries", "CHILDREN")
                        .param("areas", "Throughout Wales", "Cardiff", "Kenya"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("message", "Preferences saved"));

        verify(preferenceService).setPreferences(1L, List.of(CharityCategory.ANIMALS, CharityCategory.HEALTH),
                List.of(CharityBeneficiary.CHILDREN), List.of("Throughout Wales", "Cardiff", "Kenya"));
    }

    @Test
    void savingWithNothingTickedClearsPreferences() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice()))
                .andExpect(redirectedUrl("/profile"));

        verify(preferenceService).setPreferences(1L, List.of(), List.of(), List.of());
    }

    @Test
    void unknownCategoryIsRejected() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice()).param("categories", "NOT_A_CATEGORY"))
                .andExpect(status().isBadRequest());

        verify(preferenceService, never()).setPreferences(anyLong(), any(), any(), any());
    }

    @Test
    void unknownBeneficiaryIsRejected() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice()).param("beneficiaries", "NOT_A_GROUP"))
                .andExpect(status().isBadRequest());

        verify(preferenceService, never()).setPreferences(anyLong(), any(), any(), any());
    }

    @Test
    void unknownAreaShowsAnError() throws Exception {
        when(preferenceService.setPreferences(1L, List.of(), List.of(), List.of("Atlantis")))
                .thenThrow(new IllegalArgumentException("Unknown area: Atlantis"));

        mvc.perform(post("/profile/preferences").with(asAlice()).param("areas", "Atlantis"))
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("error", "Some of those areas aren't ones we know. Nothing was saved."))
                .andExpect(flash().attributeCount(1));
    }

    // The profile's form comes from the shared fragment, and says which page it's on
    @Test
    void profileFormIsMarkedAsFromTheProfile() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(content().string(containsString("<input type=\"hidden\" name=\"from\" value=\"profile\">")))
                .andExpect(content().string(containsString("Save preferences")));
    }

    // First login: the welcome page shows the same form, with the user's saved choices ticked
    @Test
    void welcomePageShowsThePreferencesForm() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(
                new UserPreferences(Set.of(CharityCategory.ANIMALS), Set.of(), Set.of("Leeds City")));

        mvc.perform(get("/welcome").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(view().name("welcome"))
                .andExpect(model().attributeExists("categories", "beneficiaries", "regions",
                        "localAuthorityGroups", "countryGroups", "preferences", "whereScope"))
                .andExpect(content().string(containsString("Welcome, <span>alice</span>!")))
                .andExpect(content().string(containsString("action=\"/profile/preferences\"")))
                .andExpect(content().string(containsString("<input type=\"hidden\" name=\"from\" value=\"welcome\">")))
                .andExpect(content().string(containsString("Save and see charities")))
                .andExpect(content().string(containsString("<a href=\"/\" class=\"text-stone-500 underline-offset-2 hover:text-stone-900 hover:underline\">Skip for now</a>")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"ANIMALS\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                .andExpect(content().string(matchesPattern("(?s).*value=\"Leeds City\"\\s+class=\"[^\"]*\" checked=\"checked\".*")))
                // the page doesn't need the profile's other sections
                .andExpect(content().string(not(containsString("<section id=\"top-up\""))));

        verify(savedCharityService, never()).savedCharities(anyLong());
    }

    // "What they do" on both pages: Discover's 15 causes by short name, in its grid order. Whole <span>s, because
    // some short names are part of the long ones (e.g. "Education / training").
    @ParameterizedTest
    @ValueSource(strings = {"/profile", "/welcome"})
    void preferencesOfferTheFifteenCausesByShortName(String page) throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(
                new UserPreferences(Set.of(CharityCategory.RELIGION), Set.of(), Set.of()));

        mvc.perform(get(page).with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(stringContainsInOrder(Stream.of("Education", "Health", "Disability",
                        "Poverty", "Overseas Aid", "Housing", "Faith", "Arts &amp; Culture", "Sport", "Animals",
                        "Environment", "Community", "Forces &amp; Veterans", "Human Rights", "Leisure")
                        .map(name -> "<span>" + name + "</span>").toList())))
                .andExpect(content().string(not(containsString("value=\"GENERAL\""))))
                .andExpect(content().string(not(containsString("value=\"OTHER\""))))
                .andExpect(content().string(matchesPattern("(?s).*value=\"RELIGION\"\\s+class=\"[^\"]*\" checked=\"checked\".*")));
    }

    @Test
    void charityAccountsCannotSeeTheWelcomePage() throws Exception {
        mvc.perform(get("/welcome").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY))))
                .andExpect(status().isForbidden());
    }

    @Test
    void savingFromTheWelcomePageGoesHome() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice())
                        .param("categories", "ANIMALS")
                        .param("areas", "Leeds City")
                        .param("from", "welcome"))
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attribute("notice", ProfilePageController.WELCOME_SAVED))
                .andExpect(flash().attributeCount(1));

        verify(preferenceService).setPreferences(1L, List.of(CharityCategory.ANIMALS), List.of(), List.of("Leeds City"));
    }

    @Test
    void unknownAreaFromTheWelcomePageGoesBackToIt() throws Exception {
        when(preferenceService.setPreferences(1L, List.of(), List.of(), List.of("Atlantis")))
                .thenThrow(new IllegalArgumentException("Unknown area: Atlantis"));

        mvc.perform(post("/profile/preferences").with(asAlice()).param("areas", "Atlantis").param("from", "welcome"))
                .andExpect(redirectedUrl("/welcome"))
                .andExpect(flash().attribute("error", "Some of those areas aren't ones we know. Nothing was saved."));
    }

    // Only "welcome" changes where saving goes, so the form can't be used to redirect anywhere else
    @Test
    void anyOtherFromGoesBackToTheProfile() throws Exception {
        mvc.perform(post("/profile/preferences").with(asAlice()).param("from", "https://evil.example/"))
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("message", "Preferences saved"));
    }

    @Test
    void topUpAddsPoundsAsPence() throws Exception {
        mvc.perform(post("/profile/top-up").with(asAlice()).param("amount", "5.00"))
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attribute("message", "Added £5.00 to your balance"));

        verify(userService).topUp(1L, 500);
    }

    @Test
    void topUpRejectsOutOfRangeAmounts() throws Exception {
        for (String amount : List.of("0", "-5", "100.01", "5.001")) {
            mvc.perform(post("/profile/top-up").with(asAlice()).param("amount", amount))
                    .andExpect(redirectedUrl("/profile"))
                    .andExpect(flash().attribute("error", "Enter an amount from £0.01 to £100.00"));
        }
        mvc.perform(post("/profile/top-up").with(asAlice()))
                .andExpect(flash().attribute("error", "Enter an amount from £0.01 to £100.00"));

        verify(userService, never()).topUp(anyLong(), anyInt());
    }

    @Test
    void charityAccountsCannotTopUpHere() throws Exception {
        mvc.perform(post("/profile/top-up").param("amount", "500").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY))))
                .andExpect(status().isForbidden());

        verify(userService, never()).topUp(eq(1L), anyInt());
    }

    @Test
    void showsSavedCharitiesWithLinksToTheirPages() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(new UserPreferences(Set.of(), Set.of(), Set.of()));
        Charity oxfam = new Charity(null, "Oxfam", 202918L, 0);
        oxfam.setId(7L);
        Charity demo = new Charity(null, "Demo Charity", 0); // dev-seeded: no registered number, so no page
        demo.setId(8L);
        when(savedCharityService.savedCharities(1L)).thenReturn(List.of(oxfam, demo));

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Saved charities")))
                .andExpect(content().string(containsString("href=\"/charities/202918\"")))
                .andExpect(content().string(containsString("Demo Charity")))
                .andExpect(content().string(containsString("action=\"/profile/saved-charities/7/delete\"")))
                .andExpect(content().string(containsString("action=\"/profile/saved-charities/8/delete\"")))
                .andExpect(content().string(not(containsString("You haven't saved any charities yet"))));
    }

    @Test
    void showsAMessageWhenNoCharitiesAreSaved() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(new UserPreferences(Set.of(), Set.of(), Set.of()));
        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(content().string(containsString("You haven't saved any charities yet")));
    }

    @Test
    void removeUnsavesTheCharity() throws Exception {
        mvc.perform(post("/profile/saved-charities/7/delete").with(asAlice()))
                .andExpect(redirectedUrl("/profile#saved"))
                .andExpect(flash().attribute("message", "Removed from your saved charities"));

        verify(savedCharityService).unsave(1L, 7L);
    }

    @Test
    void charityAccountsCannotRemoveSavedCharities() throws Exception {
        mvc.perform(post("/profile/saved-charities/7/delete").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY))))
                .andExpect(status().isForbidden());

        verify(savedCharityService, never()).unsave(anyLong(), anyLong());
    }

    @Test
    void historyShowsDonationMessages() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        Transaction withMessage = donation(2L, "Save the Bees", 250);
        withMessage.setMessage("Buzz buzz <3");
        when(transactionService.donationsBy(1L)).thenReturn(List.of(withMessage, donation(1L, "Shelter", 1200)));

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                // escaped, so a message can't inject HTML
                .andExpect(content().string(containsString(">Buzz buzz &lt;3<")));
    }

    @Test
    void historyMarksAnonymousDonations() throws Exception {
        when(preferenceService.preferencesFor(1L)).thenReturn(UserPreferences.none());
        Transaction anonymous = donation(2L, "Save the Bees", 250);
        anonymous.setAnonymous(true);
        when(transactionService.donationsBy(1L)).thenReturn(List.of(anonymous));

        mvc.perform(get("/profile").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">(anonymous)<")));
    }
}
