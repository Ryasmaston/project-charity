package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.ScheduleFrequency;
import com.example.project_charity.model.ScheduleStatus;
import com.example.project_charity.model.ScheduleTargetType;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.DonationTimeline;
import com.example.project_charity.service.GiverTier;
import com.example.project_charity.service.GiverTierThresholds;
import com.example.project_charity.service.Milestone;
import com.example.project_charity.service.GivingPortfolio;
import com.example.project_charity.service.GivingPortfolio.CauseGiving;
import com.example.project_charity.service.GivingPortfolio.CharityGiving;
import com.example.project_charity.service.GivingPortfolio.Slice;
import com.example.project_charity.service.GivingService;
import com.example.project_charity.service.ScheduleSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

// The "Your giving" page, with security on so the shared header and the role check are real
@WebMvcTest(GivingPageController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class GivingPageControllerWebTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AccountRoleResolver roleResolver;
    @MockitoBean
    private GivingService givingService;

    private final User alice = new User(7L, "auth0|alice", "alice", "alice@example.com", 1500);

    private static OidcLoginRequestPostProcessor asAlice() {
        return oidcLogin()
                .idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
    }

    @BeforeEach
    void setUp() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
    }

    private static GivingPortfolio portfolio() {
        Transaction t = new Transaction(null, null, 1250);
        t.setCreatedAt(Instant.parse("2026-12-01T10:00:00Z"));
        return new GivingPortfolio(1750, 3, 2, 2167,
                List.of(new CharityGiving(1L, "Oxfam", 202918L, 1250, 2, Instant.parse("2026-12-01T10:00:00Z")),
                        new CharityGiving(2L, "Local Friends", null, 500, 1, Instant.parse("2026-11-20T10:00:00Z"))),
                List.of(new CauseGiving("Animals", 1750)),
                List.of(new Slice("Oxfam", 1250, 71, "/charities/202918", false),
                        new Slice("Local Friends", 500, 29, null, false)),
                List.of(new Slice("Animals", 1750, 100, null, false)),
                DonationTimeline.of(List.of(t), NOW),
                List.of(new ScheduleSummary(4L, ScheduleTargetType.CHARITY, "Oxfam", 500, ScheduleFrequency.WEEKLY,
                        1, null, LocalDate.of(2026, 12, 14), ScheduleStatus.ACTIVE, null, List.of())),
                new GiverTierThresholds().standingFor(1750, Set.of(Milestone.CHOSE_CAUSES)), Map.of());
    }

    private static GivingPortfolio empty() {
        return new GivingPortfolio(0, 0, 0, 0, List.of(), List.of(), List.of(), List.of(),
                DonationTimeline.of(List.of(), NOW), List.of(), new GiverTierThresholds().standingFor(0, Set.of()), Map.of());
    }

    // Every step and a schedule done: the tier is then down to the money
    private static final Set<Milestone> ALL = EnumSet.allOf(Milestone.class);

    private static GivingPortfolio withStanding(long totalGivenPence, Set<Milestone> milestones) {
        return withStanding(totalGivenPence, milestones, List.of(), Map.of());
    }

    private static GivingPortfolio withStanding(long totalGivenPence, Set<Milestone> milestones,
                                                List<CauseGiving> byCause, Map<GiverTier, Instant> earned) {
        GivingPortfolio e = empty();
        return new GivingPortfolio(totalGivenPence, e.donationCount(), e.charityCount(), e.monthlyScheduledPence(),
                e.byCharity(), byCause, e.charitySlices(), e.causeSlices(), e.timeline(), e.upcoming(),
                new GiverTierThresholds().standingFor(totalGivenPence, milestones), earned);
    }

    @Test
    void showsTotalsAllocationChartsUpcomingAndCharities() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(portfolio());

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(view().name("giving/index"))
                .andExpect(model().attributeExists("portfolio"))
                .andExpect(content().string(containsString("<p id=\"total-given\" class=\"text-3xl font-semibold tabular-nums\">£17.50</p>")))
                .andExpect(content().string(containsString(">£21.67</p>")))
                // the donut's legend rows carry its data
                .andExpect(content().string(containsString("data-label=\"Oxfam\" data-percentage=\"71\" data-muted=\"false\"")))
                .andExpect(content().string(containsString("<a href=\"/charities/202918\" class=\"min-w-0 flex-1 truncate text-stone-900 hover:underline\">Oxfam</a>")))
                .andExpect(content().string(containsString("<ul class=\"space-y-1 text-sm hidden\" data-view=\"cause\">")))
                // the shared chart script's tables, starting on months (the daily one hidden)
                .andExpect(content().string(containsString("<table class=\"mt-3 w-full hidden\" data-timeline=\"daily\">")))
                .andExpect(content().string(containsString("<table class=\"mt-3 w-full\" data-timeline=\"monthly\">")))
                .andExpect(content().string(containsString("data-label=\"Dec 2026\" data-raised=\"1250\"")))
                .andExpect(content().string(containsString("<script src=\"/js/dashboard-chart.js\"></script>")))
                .andExpect(content().string(containsString("<script src=\"/js/giving-allocation.js\"></script>")))
                // upcoming payments
                .andExpect(content().string(containsString("£5.00 to Oxfam")))
                .andExpect(content().string(containsString("Every Monday")))
                .andExpect(content().string(containsString("Mon 14 Dec 2026")))
                // the charities table: a charity off the register has no link
                .andExpect(content().string(containsString("block truncate font-medium text-stone-900\">Local Friends</span>")))
                .andExpect(content().string(containsString("20 Nov 2026")))
                .andExpect(content().string(not(containsString("id=\"no-giving\""))));
    }

    @Test
    void recentDonationsShowTheDonorsMessage() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(portfolio());
        when(givingService.recentDonationsFor(7L)).thenReturn(List.of(
                new GivingService.RecentDonation("Oxfam", 202918L, 1250, Instant.parse("2026-12-01T10:00:00Z"), "Keep it up"),
                new GivingService.RecentDonation("Local Friends", null, 500, Instant.parse("2026-11-20T10:00:00Z"), null)));

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"recent-donations\"")))
                .andExpect(content().string(containsString("“Keep it up”")));
    }

    @Test
    void nothingGivenShowsTheEmptyState() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(empty());

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("You haven't given yet")))
                .andExpect(content().string(containsString("No scheduled donations.")))
                .andExpect(content().string(not(containsString("id=\"allocation\""))))
                .andExpect(content().string(not(containsString("id=\"charts\""))))
                .andExpect(content().string(not(containsString("dashboard-chart.js"))));
    }

    // The shared header: "Your giving" is current, before Profile
    @Test
    void headerLinksToYourGivingAsTheCurrentPage() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(empty());

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString(
                        "<a href=\"/giving\" class=\"block rounded-md px-3 py-2 font-medium text-stone-900 hover:bg-stone-100\" aria-current=\"page\">Your giving</a>")))
                .andExpect(content().string(containsString(
                        "<a href=\"/profile\" class=\"block rounded-md px-3 py-2 text-stone-600 hover:bg-stone-100 hover:text-stone-900\">Profile</a>")));
    }

    // The tile's progress line, which links to the tier ladder further down
    private static org.hamcrest.Matcher<String> progressLink(String text) {
        return matchesPattern("(?s).*<a href=\"#tiers\"\\s+class=\"[^\"]*\">" + java.util.regex.Pattern.quote(text) + "</a>.*");
    }

    // Below Bronze: no ring or tier name, just the Getting started steps
    @Test
    void noTierShowsTheStepsToBronze() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(portfolio());   // causes chosen and £17.50 given: 2 of 4

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("<div id=\"total-given-tile\" class=\"rounded-2xl bg-emerald-800 p-6 text-white shadow-sm\">")))
                .andExpect(content().string(not(containsString("id=\"giver-tier\""))))
                .andExpect(content().string(progressLink("2 of 4 steps to Bronze")))
                .andExpect(content().string(not(containsString("id=\"tier-tagline\""))));
    }

    // Bronze with enough for Silver but no schedule
    @Test
    void missingScheduleIsNamed() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(withStanding(30_000,
                EnumSet.of(Milestone.CHOSE_CAUSES, Milestone.SAVED_CHARITY, Milestone.MADE_PIE)));

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("tier-tile tier-bronze")))
                .andExpect(content().string(progressLink("Set up a scheduled donation to reach Silver")));
    }

    @Test
    void moneyAndScheduleMissingAreBothNamed() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(withStanding(21_000,
                EnumSet.of(Milestone.CHOSE_CAUSES, Milestone.SAVED_CHARITY, Milestone.MADE_PIE)));

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(progressLink("£40.00 and a scheduled donation to Silver")));
    }

    @Test
    void tileShowsTheTierRingNameAndProgress() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(withStanding(124_000, ALL));   // £1,240: Gold

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("class=\"rounded-2xl bg-emerald-800 p-6 text-white shadow-sm tier-tile tier-gold\"")))
                .andExpect(content().string(containsString(">Gold giver</p>")))
                .andExpect(content().string(progressLink("£3,760.00 to Diamond")))
                .andExpect(content().string(containsString(
                        ">The golden crust: you hold good causes together.</p>")));
    }

    @Test
    void diamondIsTheTopTier() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(withStanding(500_000, ALL));

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("tier-tile tier-diamond")))
                .andExpect(content().string(containsString(">Diamond giver</p>")))
                .andExpect(content().string(progressLink("Top tier")));
    }

    // The tier ladder, for a Gold giver: Bronze to Gold earned, Diamond next, with its money bar
    @Test
    void ladderShowsEarnedAndNextTiers() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(withStanding(124_000, ALL));   // £1,240: Gold

        String html = mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("<section id=\"tiers\"")))
                .andExpect(content().string(containsString("Tiers never go down")))
                .andReturn().getResponse().getContentAsString();

        String gold = rung(html, "GOLD");
        assertThat(gold).contains("Earned").doesNotContain(">Next<")
                .contains(">Gold giver</h3>").contains("The golden crust: you hold good causes together.");
        String diamond = rung(html, "DIAMOND");
        assertThat(diamond).contains(">Next<").doesNotContain("Earned")
                .contains("border-emerald-500")
                .contains("£5,000 given")
                .contains(">£1,240.00 of £5,000</p>")
                .contains("aria-valuenow=\"124000\"").contains("aria-valuemax=\"500000\"")
                .contains("width: 24%")
                // the schedule is done, so it's ticked, not linked
                .contains("A scheduled donation</span><span class=\"sr-only\">, done</span>")
                .doesNotContain("/profile#schedules");
    }

    // Below Bronze: Bronze is next, its steps link to where they're done; higher tiers are neither earned nor next
    @Test
    void ladderShowsTheWayToBronzeEvenBeforeAnyGiving() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(empty());

        String html = mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("<section id=\"tiers\"")))
                .andReturn().getResponse().getContentAsString();

        String bronze = rung(html, "BRONZE");
        assertThat(bronze).contains(">Next<")
                .containsPattern("<a href=\"/discover\"\\s+class=\"[^\"]*\">Save a charity</a>")
                .containsPattern("<a href=\"/profile#causes\"\\s+class=\"[^\"]*\">Choose your causes</a>");
        String silver = rung(html, "SILVER");
        assertThat(silver).doesNotContain(">Next<").doesNotContain("Earned")
                .contains(">£0.00 of £250</p>")
                .containsPattern("<a href=\"/profile#schedules\"\\s+class=\"[^\"]*\">A scheduled donation</a>");
    }

    // Tier history: each earned tier says when, in UK time
    @Test
    void earnedTiersShowWhenTheyWereEarned() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(withStanding(124_000, ALL, List.of(), Map.of(
                GiverTier.BRONZE, Instant.parse("2026-11-03T10:00:00Z"),
                GiverTier.SILVER, Instant.parse("2026-11-20T23:30:00Z"),   // November is GMT, so still the 20th
                GiverTier.GOLD, Instant.parse("2026-12-09T08:00:00Z"))));

        String html = mvc.perform(get("/giving").with(asAlice())).andReturn().getResponse().getContentAsString();

        assertThat(rung(html, "BRONZE")).containsPattern("Earned<span\\s+class=\"earned-on\"> 3 Nov 2026</span>");
        assertThat(rung(html, "SILVER")).contains("> 20 Nov 2026</span>");
        assertThat(rung(html, "GOLD")).contains("> 9 Dec 2026</span>");
        assertThat(rung(html, "DIAMOND")).doesNotContain("earned-on");
    }

    // Summer dates are in British Summer Time: 23:30 UTC is the next day in London
    @Test
    void earnedDatesUseUkTime() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(withStanding(124_000, ALL, List.of(), Map.of(
                GiverTier.BRONZE, Instant.parse("2026-07-01T23:30:00Z"))));

        String html = mvc.perform(get("/giving").with(asAlice())).andReturn().getResponse().getContentAsString();

        assertThat(rung(html, "BRONZE")).contains("> 2 Jul 2026</span>");
    }

    // The share card: offered once there's a tier, with the tier, the username and the top causes. Never an amount.
    @Test
    void shareCardCarriesTheTierUsernameAndCausesButNoAmount() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(withStanding(124_000, ALL, List.of(
                new CauseGiving("Animals", 500), new CauseGiving("Not classified", 9_000),
                new CauseGiving("Poverty", 300), new CauseGiving("Health", 200), new CauseGiving("Arts", 100)), Map.of()));

        String html = mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("id=\"share-tier\"")))
                .andExpect(content().string(containsString("<script src=\"/js/share-card.js\"></script>")))
                .andReturn().getResponse().getContentAsString();

        String dialog = html.substring(html.indexOf("<dialog"), html.indexOf("</dialog>"));
        assertThat(dialog)
                .contains("data-tier=\"GOLD\"")
                .contains("data-label=\"Gold giver\"")
                .contains("data-tagline=\"The golden crust: you hold good causes together.\"")
                .contains("data-username=\"alice\"")
                // the three biggest causes, without "Not classified"
                .contains("data-causes=\"Animals|Poverty|Health\"")
                .contains("id=\"share-show-causes\"")
                .doesNotContain("£");
    }

    @Test
    void noShareCardBelowBronze() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(empty());

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(not(containsString("id=\"share-tier\""))))
                .andExpect(content().string(not(containsString("<dialog"))))
                .andExpect(content().string(not(containsString("<script src=\"/js/share-card.js\""))));
    }

    // With no classified causes, there's nothing to offer to show
    @Test
    void noCausesOptionWithoutCauses() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(withStanding(124_000, ALL));

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("data-username=\"alice\"")))
                .andExpect(content().string(not(containsString("data-causes="))))
                .andExpect(content().string(not(containsString("id=\"share-show-causes\""))));
    }

    // One rung of the ladder's HTML, from its data-tier to the next rung
    private static String rung(String html, String tier) {
        int at = html.indexOf("data-tier=\"" + tier + "\"");
        assertThat(at).as("rung " + tier).isNotNegative();
        int start = html.lastIndexOf("<li", at);
        int listEnd = html.indexOf("</ol>", at);
        int next = html.indexOf("data-tier=", at + 1);
        int end = next < 0 || next > listEnd ? listEnd : html.lastIndexOf("<li", next);
        return html.substring(start, end < 0 ? html.indexOf("</ol>", start) : end);
    }

    // The header's balance badge gets the ring too, named in its tooltip and for screen readers
    @Test
    void headerBadgeShowsTheTier() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(empty());
        when(userRepository.totalGivenPence(7L)).thenReturn(30_000L);   // £300 and a schedule: Silver
        when(userRepository.milestoneNames(7L)).thenReturn(List.of("SET_UP_SCHEDULE"));

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("tier-silver")))
                .andExpect(content().string(containsString("title=\"Silver giver · £300.00 given\"")))
                .andExpect(content().string(containsString("<span class=\"sr-only\">, Silver giver</span>")))
                .andExpect(content().string(containsString("@import url(\"/css/tiers.css\");")));
    }

    // Below Bronze: no ring, and the tooltip counts the Getting started steps left
    @Test
    void headerBadgeHasNoRingBelowBronze() throws Exception {
        when(givingService.portfolioFor(7L)).thenReturn(empty());
        when(userRepository.totalGivenPence(7L)).thenReturn(4_999L);
        when(userRepository.milestoneNames(7L)).thenReturn(List.of("SAVED_CHARITY"));

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(content().string(containsString("<span id=\"nav-balance\"")))
                // the badge has no ring (the tier ladder further down has its own Bronze pill)
                .andExpect(content().string(not(matchesPattern("(?s).*href=\"/profile#top-up\"[^>]*tier-bronze.*"))))
                .andExpect(content().string(containsString("title=\"2 steps to Bronze\"")))
                .andExpect(content().string(not(containsString(" giver · "))));
    }

    @Test
    void charityAccountsCannotSeeIt() throws Exception {
        mvc.perform(get("/giving").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY))))
                .andExpect(status().isForbidden());
    }

    @Test
    void needsLogin() throws Exception {
        mvc.perform(get("/giving"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/oauth2/authorization/okta")));
    }

    @Test
    void unknownLocalUserIs404() throws Exception {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.empty());

        mvc.perform(get("/giving").with(asAlice()))
                .andExpect(status().isNotFound());
    }
}
