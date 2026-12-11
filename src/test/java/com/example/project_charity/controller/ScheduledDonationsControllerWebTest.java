package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.ScheduleFrequency;
import com.example.project_charity.model.ScheduleTargetType;
import com.example.project_charity.model.ScheduledDonation;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import com.example.project_charity.service.InsufficientPointsException;
import com.example.project_charity.service.InvalidScheduleException;
import com.example.project_charity.service.ScheduleNotFoundException;
import com.example.project_charity.service.ScheduledDonationService;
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

import java.time.LocalDate;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ScheduledDonationsController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class ScheduledDonationsControllerWebTest {

    private static final LocalDate MON_14_DEC = LocalDate.of(2026, 12, 14);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ScheduledDonationService scheduledDonationService;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AccountRoleResolver roleResolver;

    private final User alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);

    private static OidcLoginRequestPostProcessor asAlice() {
        return oidcLogin().idToken(t -> t.subject("auth0|alice"))
                .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_USER));
    }

    @BeforeEach
    void setUp() {
        when(userRepository.findByAuth0Id("auth0|alice")).thenReturn(Optional.of(alice));
    }

    @Test
    void createsAScheduleAndSaysWhenItFirstPays() throws Exception {
        ScheduledDonation created = new ScheduledDonation();
        created.setNextRunOn(MON_14_DEC);
        when(scheduledDonationService.create(1L, ScheduleTargetType.CHARITY, 3L, 250, ScheduleFrequency.WEEKLY, MON_14_DEC))
                .thenReturn(created);

        mvc.perform(post("/profile/schedules").with(asAlice())
                        .param("target", "charity:3").param("amount", "250").param("frequency", "WEEKLY")
                        .param("startOn", "2026-12-14"))
                .andExpect(redirectedUrl("/profile#schedules"))
                .andExpect(flash().attribute("scheduleMessage", "Scheduled. The first payment is on Monday 14 December."));
    }

    // The form opens again with the same charity or pie picked
    @Test
    void anInvalidScheduleReturnsToTheFormWithTheTargetStillPicked() throws Exception {
        when(scheduledDonationService.create(1L, ScheduleTargetType.PIE, 5L, 0, ScheduleFrequency.MONTHLY, MON_14_DEC))
                .thenThrow(new InvalidScheduleException("Enter a whole number of points from 1 to 10000"));

        mvc.perform(post("/profile/schedules").with(asAlice())
                        .param("target", "pie:5").param("amount", "0").param("frequency", "MONTHLY").param("startOn", "2026-12-14"))
                .andExpect(redirectedUrl("/profile?schedule=pie:5#schedules"))
                .andExpect(flash().attribute("scheduleError", "Enter a whole number of points from 1 to 10000"));
    }

    @Test
    void anUnknownTargetOrFrequencyIsRejected() throws Exception {
        mvc.perform(post("/profile/schedules").with(asAlice())
                        .param("target", "user:2").param("amount", "100").param("frequency", "WEEKLY").param("startOn", "2026-12-14"))
                .andExpect(redirectedUrl("/profile#schedules"))
                .andExpect(flash().attribute("scheduleError", "Choose a charity or one of your pies"));
        verify(scheduledDonationService, never()).create(any(), any(), any(), any(), any(), any());

        // An unknown frequency reaches the service as null, which explains what's missing
        when(scheduledDonationService.create(1L, ScheduleTargetType.CHARITY, 3L, 100, null, MON_14_DEC))
                .thenThrow(new InvalidScheduleException("Choose how often to donate"));
        mvc.perform(post("/profile/schedules").with(asAlice())
                        .param("target", "charity:3").param("amount", "100").param("frequency", "HOURLY").param("startOn", "2026-12-14"))
                .andExpect(flash().attribute("scheduleError", "Choose how often to donate"));
    }

    // A missing or malformed date reaches the service as null, which says what's wanted
    @Test
    void aMalformedFirstDateIsPassedOnAsMissing() throws Exception {
        when(scheduledDonationService.create(1L, ScheduleTargetType.CHARITY, 3L, 100, ScheduleFrequency.WEEKLY, null))
                .thenThrow(new InvalidScheduleException("Choose a first payment date from tomorrow to 12 months ahead"));

        for (String startOn : new String[]{"14/12/2026", "2026-02-30", ""}) {
            mvc.perform(post("/profile/schedules").with(asAlice())
                            .param("target", "charity:3").param("amount", "100").param("frequency", "WEEKLY").param("startOn", startOn))
                    .andExpect(flash().attribute("scheduleError", "Choose a first payment date from tomorrow to 12 months ahead"));
        }
    }

    @Test
    void payNowSaysWhenTheNextPaymentIs() throws Exception {
        when(scheduledDonationService.payNow(1L, 7L)).thenReturn(LocalDate.of(2026, 12, 21));

        mvc.perform(post("/profile/schedules/7/pay-now").with(asAlice()))
                .andExpect(redirectedUrl("/profile#schedules"))
                .andExpect(flash().attribute("scheduleMessage", "Donated. The next payment is on Monday 21 December."));
    }

    @Test
    void payNowExplainsWhyItCouldNotPay() throws Exception {
        when(scheduledDonationService.payNow(1L, 7L)).thenThrow(new InsufficientPointsException("Not enough points"));
        when(scheduledDonationService.payNow(1L, 8L)).thenThrow(new ScheduleNotFoundException("Schedule not found"));
        when(scheduledDonationService.payNow(1L, 9L)).thenThrow(new InvalidScheduleException("Resume this schedule before paying it"));

        mvc.perform(post("/profile/schedules/7/pay-now").with(asAlice()))
                .andExpect(flash().attribute("scheduleError", "You don't have enough points for this payment. Top up first."));
        mvc.perform(post("/profile/schedules/8/pay-now").with(asAlice()))
                .andExpect(flash().attribute("scheduleError", "That schedule no longer exists."));
        mvc.perform(post("/profile/schedules/9/pay-now").with(asAlice()))
                .andExpect(flash().attribute("scheduleError", "Resume this schedule before paying it"));
    }

    @Test
    void pauseResumeAndDelete() throws Exception {
        when(scheduledDonationService.resume(1L, 7L)).thenReturn(MON_14_DEC);

        mvc.perform(post("/profile/schedules/7/pause").with(asAlice()))
                .andExpect(flash().attribute("scheduleMessage", "Schedule paused. Nothing will be paid until you resume it."));
        mvc.perform(post("/profile/schedules/7/resume").with(asAlice()))
                .andExpect(flash().attribute("scheduleMessage", "Schedule resumed. The next payment is on Monday 14 December."));
        mvc.perform(post("/profile/schedules/7/delete").with(asAlice()))
                .andExpect(flash().attribute("scheduleMessage", "Schedule deleted. Past donations stay in your history."));

        verify(scheduledDonationService).pause(1L, 7L);
        verify(scheduledDonationService).delete(1L, 7L);
    }

    @Test
    void resumeExplainsWhyItCannot() throws Exception {
        doThrow(new InvalidScheduleException("The pie this paid into was deleted. Delete this schedule and set up a new one."))
                .when(scheduledDonationService).resume(1L, 7L);

        mvc.perform(post("/profile/schedules/7/resume").with(asAlice()))
                .andExpect(flash().attribute("scheduleError", containsString("was deleted")));
    }

    @Test
    void charityAccountsCannotUseSchedules() throws Exception {
        mvc.perform(post("/profile/schedules/7/pay-now").with(oidcLogin()
                        .authorities(new SimpleGrantedAuthority(AccountRoleResolver.ROLE_CHARITY))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(scheduledDonationService);
    }

    @Test
    void needsLogin() throws Exception {
        mvc.perform(post("/profile/schedules/7/pay-now"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/oauth2/authorization/okta")));
        verify(scheduledDonationService, never()).payNow(anyLong(), anyLong());
    }
}
