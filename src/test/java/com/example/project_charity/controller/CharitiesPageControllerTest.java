package com.example.project_charity.controller;

import com.example.project_charity.charitycommission.CharityCommissionUnavailableException;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.CharityLogo;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.CharityLogoService;
import com.example.project_charity.service.CharityProfile;
import com.example.project_charity.service.CharityProfileService;
import com.example.project_charity.service.CharitySocialService;
import com.example.project_charity.service.CharitySocialService.SocialFeed;
import com.example.project_charity.service.SavedCharityService;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.junit.jupiter.api.AfterEach;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.regex.Pattern;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CharitiesPageController.class)
@AutoConfigureMockMvc(addFilters = false)
public class CharitiesPageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    // Needed by NavModelAdvice (the shared header's balance badge), which every @WebMvcTest loads
    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private CharityProfileService charityProfileService;

    @MockitoBean
    private SavedCharityService savedCharityService;

    // Unstubbed (null), so pages show no "Latest posts" unless a test says otherwise
    @MockitoBean
    private CharitySocialService charitySocialService;

    // Unstubbed, so every charity counts as not registered with us unless a test says otherwise
    @MockitoBean
    private CharityRepository charityRepository;

    @MockitoBean
    private CharityLogoService charityLogoService;

    // Security filters are off here, so log in by putting the account straight into the security context
    private static void loginAs(String role) {
        OidcIdToken idToken = OidcIdToken.withTokenValue("token").subject("auth0|someone").build();
        var authorities = List.of(new SimpleGrantedAuthority(role));
        SecurityContextHolder.getContext().setAuthentication(new OAuth2AuthenticationToken(
                new DefaultOidcUser(authorities, idToken, "sub"), authorities, "auth0"));
    }

    @AfterEach
    void logOut() {
        SecurityContextHolder.clearContext();
    }

    private static Charity oxfamAccount() {
        Charity account = new Charity("auth0|oxfam", "Oxfam GB", 202918L, 0);
        account.setId(42L);
        return account;
    }

    private static final CharityProfile OXFAM = CharityProfile.builder()
            .registeredNumber(202918).name("OXFAM").activities("Working to end poverty.")
            .address("Oxfam House, OX4 2JY").phone("0300 200 1300").email("enquiries@oxfam.org.uk")
            .website("https://www.oxfam.org.uk")
            .whatItDoes(List.of("Overseas Aid/famine Relief"))
            .whoItHelps(List.of("The General Public/mankind"))
            .howItHelps(List.of("Provides Services"))
            .build();

    private static final CharityProfile OXFAM_IN_FULL = OXFAM.toBuilder()
            .charityType("Charitable company").registeredSince("7 September 1965")
            .otherNames(List.of("OXFAM GB"))
            .warnings(List.of("This charity's annual return or accounts are overdue."))
            .areasInUk(List.of("Throughout England"))
            .countriesByContinent(Map.of("Africa", List.of("Kenya", "Uganda")))
            .charitableObjects("To relieve poverty.")
            .giftAid(true)
            .finances(new CharityProfile.Finances("31 March 2025", 339_366_903L, 362_636_196L))
            .spending(List.of(new CharityProfile.Share("Charitable activities", 300, 77)))
            .incomeSources(List.of(new CharityProfile.Share("Donations and legacies", 200, 50)))
            .governmentFunding(25_000_000L)
            .history(List.of(new CharityProfile.FinancialYear("Mar 2025", 400, 390, 100, 98)))
            .people(new CharityProfile.People(4084L, 28920L, 10L))
            .payBands(List.of(new CharityProfile.PayBand("£60,001 – £70,000", 50)))
            .trustees(List.of("Jane Smith"))
            .policies(List.of("Safeguarding vulnerable beneficiaries"))
            .otherRegulators(List.of(new CharityProfile.Link("Ofsted", "https://www.ofsted.gov.uk")))
            .regulatoryReports(List.of(new CharityProfile.Report("Official warning", "https://example.org/r", "5 January 2023")))
            .build();

    // The list page was removed: search is in the nav bar and the random button is on the home page
    @Test
    public void testCharitiesListPageIsGone() throws Exception {
        mockMvc.perform(get("/charities"))
                .andExpect(status().isNotFound());
    }

    @Test
    public void testCharityPageShowsProfile() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM));

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(view().name("charities/show"))
                .andExpect(model().attribute("charity", OXFAM))
                .andExpect(content().string(containsString("OXFAM")))
                .andExpect(content().string(stringContainsInOrder("aria-hidden=\"true\"><span>O</span>", ">OXFAM</h1>")))
                .andExpect(content().string(stringContainsInOrder("<head>", "<script src=\"/js/charity-avatar.js\"></script>", "</head>")))
                .andExpect(content().string(containsString("Working to end poverty.")))
                .andExpect(content().string(containsString("Overseas Aid/famine Relief")))
                .andExpect(content().string(containsString("Oxfam House, OX4 2JY")))
                .andExpect(content().string(containsString("tel:0300 200 1300")))
                .andExpect(content().string(containsString("mailto:enquiries@oxfam.org.uk")))
                .andExpect(content().string(containsString("https://www.oxfam.org.uk")))
                .andExpect(content().string(containsString("id=\"nav-search\"")));
    }

    @Test
    public void testCharityPageHidesMissingContactDetails() throws Exception {
        CharityProfile noContact = CharityProfile.builder().registeredNumber(1).name("Quiet Charity").build();
        when(charityProfileService.findClassicCharity(1)).thenReturn(Optional.of(noContact));

        mockMvc.perform(get("/charities/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No public contact details")))
                .andExpect(content().string(not(containsString("mailto:"))))
                .andExpect(content().string(not(containsString("At a glance"))))
                .andExpect(content().string(not(containsString("Where it works"))))
                .andExpect(content().string(not(containsString("People and governance"))));
    }

    @Test
    public void testCharityPageShowsEveryExtraSection() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM_IN_FULL));

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Registered since")))
                .andExpect(content().string(containsString("7 September 1965")))
                .andExpect(content().string(containsString("Also known as")))
                .andExpect(content().string(containsString("accounts are overdue")))
                .andExpect(content().string(containsString("Throughout England")))
                .andExpect(content().string(containsString("Kenya, Uganda")))
                .andExpect(content().string(containsString("To relieve poverty.")))
                .andExpect(content().string(containsString("Registered with HMRC")))
                .andExpect(content().string(containsString("£339,366,903")))
                .andExpect(content().string(containsString("77%")))
                .andExpect(content().string(containsString("£25,000,000")))
                .andExpect(content().string(containsString("Mar 2025")))
                .andExpect(content().string(containsString("28,920")))
                .andExpect(content().string(containsString("£60,001 – £70,000")))
                .andExpect(content().string(containsString("Jane Smith")))
                .andExpect(content().string(containsString("Safeguarding vulnerable beneficiaries")))
                .andExpect(content().string(containsString("https://www.ofsted.gov.uk")))
                .andExpect(content().string(containsString("Official warning")));
    }

    @Test
    public void testExcludedOrUnknownCharityIs404() throws Exception {
        when(charityProfileService.findClassicCharity(1139086)).thenReturn(Optional.empty());

        mockMvc.perform(get("/charities/1139086"))
                .andExpect(status().isNotFound());
    }

    @Test
    public void testApiOutageIs503() throws Exception {
        when(charityProfileService.findClassicCharity(202918))
                .thenThrow(new CharityCommissionUnavailableException("down", null));

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(view().name("charities/unavailable"));
    }

    // --- Logo in the charity's avatar ---

    @Test
    public void testAvatarSitsBesideTheWholeHeadingAndTheButtonsComeAfterIt() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM_IN_FULL));
        when(charityRepository.findByCharityNumber(202918L)).thenReturn(Optional.of(oxfamAccount()));
        loginAs(AccountRoleResolver.ROLE_USER);

        String page = mockMvc.perform(get("/charities/202918"))
                .andExpect(content().string(stringContainsInOrder("<div id=\"charity-heading\"",
                        "h-20 w-20 rounded-2xl text-2xl\"", "aria-hidden=\"true\"><span>O</span>", "src=\"/charities/202918/logo\"", ">OXFAM</h1>",
                        "Registered charity number", "Also known as", "Schedule donations")))
                .andReturn().getResponse().getContentAsString();

        // Between the heading block's start and the button, only the buttons' own <div> is still open: the heading
        // block has closed, so the buttons sit under it, not inside it
        String fromHeadingToButton = page.substring(page.indexOf("<div id=\"charity-heading\""),
                page.indexOf("Schedule donations"));
        assertThat(count(fromHeadingToButton, "<div") - count(fromHeadingToButton, "</div>"), is(1));
    }

    private static int count(String text, String tag) {
        return text.split(Pattern.quote(tag), -1).length - 1;
    }

    @Test
    public void testLogoIsServedWithADayLongCache() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G'};
        when(charityLogoService.logoFor(202918)).thenReturn(Optional.of(
                new CharityLogo(202918L, png, "image/png", CharityLogo.Status.FOUND, Instant.now())));

        mockMvc.perform(get("/charities/202918/logo"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(png))
                .andExpect(header().string("Cache-Control", "max-age=86400"));
    }

    // Nothing stored yet (a lookup is queued, running or was skipped): not cached, so the next visit asks again
    @Test
    public void testLogoNotFoundYetIs404AndNotCached() throws Exception {
        // logoFor starts the background lookup (CharityLogoServiceTest); here it has nothing yet
        when(charityLogoService.logoFor(202918)).thenReturn(Optional.empty());

        mockMvc.perform(get("/charities/202918/logo"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(charityLogoService).logoFor(202918);
    }

    @ParameterizedTest
    @EnumSource(value = CharityLogo.Status.class, names = {"NONE", "FAILED"})
    public void testStoredNoLogoIs404WithAnHourLongCache(CharityLogo.Status status) throws Exception {
        when(charityLogoService.logoFor(202918)).thenReturn(Optional.of(
                new CharityLogo(202918L, null, null, status, Instant.now())));

        mockMvc.perform(get("/charities/202918/logo"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "max-age=3600"));
    }

    // --- Donate button ---

    @Test
    public void testRegisteredCharityShowsDonateFormToUsers() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM));
        when(charityRepository.findByCharityNumber(202918L)).thenReturn(Optional.of(oxfamAccount()));

        loginAs(AccountRoleResolver.ROLE_USER);

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("registeredCharity", new CharitiesPageController.RegisteredCharity(42L, "Oxfam GB")))
                .andExpect(content().string(containsString("Donate to <span>Oxfam GB</span>")))
                .andExpect(content().string(containsString("id=\"donate-form\"")))
                .andExpect(content().string(containsString("data-charity-id=\"42\"")))
                .andExpect(content().string(containsString("/api/users/me/donations")))
                .andExpect(content().string(not(containsString("disabled=\"disabled\""))))
                .andExpect(content().string(not(containsString("Only user accounts can donate"))))
                .andExpect(content().string(not(containsString("isn't registered with Project Charity"))));
    }

    @Test
    public void testRegisteredCharityDisablesDonateFormForCharityAccounts() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM));
        when(charityRepository.findByCharityNumber(202918L)).thenReturn(Optional.of(oxfamAccount()));

        loginAs(AccountRoleResolver.ROLE_CHARITY);

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"donate-form\"")))
                .andExpect(content().string(containsString("disabled=\"disabled\"")))
                .andExpect(content().string(containsString("Only user accounts can donate.")))
                .andExpect(content().string(not(containsString("/api/users/me/donations"))));
    }

    @Test
    public void testUnregisteredCharityExplainsItCantReceiveDonations() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM));

        loginAs(AccountRoleResolver.ROLE_USER);

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("registeredCharity", (Object) null))
                .andExpect(content().string(containsString("isn't registered with Project Charity yet")))
                .andExpect(content().string(not(containsString("donate-form"))))
                .andExpect(content().string(not(containsString("/api/users/me/donations"))));
    }

    @Test
    public void testUnknownCharityIs404WithoutLookingForAnAccount() throws Exception {
        when(charityProfileService.findClassicCharity(1139086)).thenReturn(Optional.empty());

        mockMvc.perform(get("/charities/1139086"))
                .andExpect(status().isNotFound());
        verify(charityRepository, never()).findByCharityNumber(any());
    }

    // --- Random charity button ---

    @Test
    public void testCharityPageShowsFacebookPosts() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM));
        when(charitySocialService.feedFor(202918, "https://www.oxfam.org.uk")).thenReturn(new SocialFeed(
                "https://www.facebook.com/oxfamgb",
                "https://www.facebook.com/plugins/page.php?href=https%3A%2F%2Fwww.facebook.com%2Foxfamgb&show_posts=true",
                null));

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Latest posts")))
                .andExpect(content().string(containsString(
                        "src=\"https://www.facebook.com/plugins/page.php?href=https%3A%2F%2Fwww.facebook.com%2Foxfamgb&amp;show_posts=true\"")))
                .andExpect(content().string(containsString("href=\"https://www.facebook.com/oxfamgb\"")))
                .andExpect(content().string(not(containsString("cdn.curator.io"))));
    }

    @Test
    public void testCharityPageShowsCuratorFeed() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM));
        when(charitySocialService.feedFor(202918, "https://www.oxfam.org.uk"))
                .thenReturn(new SocialFeed(null, null, "abc-123"));

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Latest posts")))
                .andExpect(content().string(containsString("src=\"https://cdn.curator.io/published/abc-123.js\"")))
                .andExpect(content().string(not(containsString("facebook.com/plugins"))));
    }

    @Test
    public void testCharityPageHidesLatestPostsWhenThereAreNone() throws Exception {
        when(charityProfileService.findClassicCharity(202918)).thenReturn(Optional.of(OXFAM));
        when(charitySocialService.feedFor(202918, "https://www.oxfam.org.uk"))
                .thenReturn(new SocialFeed(null, null, null));

        mockMvc.perform(get("/charities/202918"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Latest posts"))));
    }

    @Test
    public void testRandomCharityRedirectsToItsPage() throws Exception {
        when(charityProfileService.randomClassicCharity()).thenReturn(OptionalLong.of(202918));

        mockMvc.perform(get("/charities/random"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/charities/202918"));
    }

    @Test
    public void testRandomCharityGoesBackHomeWithAMessageWhenNoneFound() throws Exception {
        when(charityProfileService.randomClassicCharity()).thenReturn(OptionalLong.empty());

        mockMvc.perform(get("/charities/random"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attribute("message", CharitiesPageController.NO_RANDOM_CHARITY));
    }

    @Test
    public void testRandomCharityShowsUnavailablePageWhenCommissionIsDown() throws Exception {
        when(charityProfileService.randomClassicCharity())
                .thenThrow(new CharityCommissionUnavailableException("down", null));

        mockMvc.perform(get("/charities/random"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(view().name("charities/unavailable"));
    }
}
