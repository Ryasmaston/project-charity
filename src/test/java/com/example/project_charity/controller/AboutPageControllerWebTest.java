package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.security.AccountRoleResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The About page, its link in the header bar, and the account menu starting with Top up
@WebMvcTest(AboutPageController.class)
@Import({SecurityConfig.class, UserControllerWebTest.TestOAuthConfig.class})
@TestPropertySource(properties = {
        "okta.oauth2.issuer=https://test.auth0.example/",
        "okta.oauth2.client-id=test-client-id",
        "okta.oauth2.client-secret=test-client-secret"
})
class AboutPageControllerWebTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AccountRoleResolver roleResolver;

    private static OidcLoginRequestPostProcessor as(String role) {
        return oidcLogin().authorities(new SimpleGrantedAuthority(role));
    }

    @Test
    void showsTheThreeSectionHeadingsInOrder() throws Exception {
        mvc.perform(get("/about").with(as(AccountRoleResolver.ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(content().string(stringContainsInOrder(List.of(
                        ">What is Slice?</h2>", ">How to use Slice</h2>", ">Who built Slice</h2>"))));
    }

    @ParameterizedTest
    @CsvSource({
            "https://github.com/Ryasmaston, Ryan Osmaston",
            "https://github.com/scottoswald, Scott Oswald",
            "https://github.com/per-aaron, Aaron Pereira",
            "https://github.com/samstewey, Sam Stewardson",
            "https://github.com/Ryasmaston/project-charity, here"
    })
    void linksOpenInANewTab(String url, String text) throws Exception {
        mvc.perform(get("/about").with(as(AccountRoleResolver.ROLE_USER)))
                .andExpect(content().string(containsString("href=\"" + url + "\" target=\"_blank\" rel=\"noopener noreferrer\""
                        + " class=\"text-emerald-700 hover:underline\">" + text + "</a>")));
    }

    // About is in the bar for every account type (not the menu), highlighted while on /about
    @ParameterizedTest
    @ValueSource(strings = {AccountRoleResolver.ROLE_USER, AccountRoleResolver.ROLE_CHARITY})
    void aboutIsInTheBarHighlighted(String role) throws Exception {
        String body = mvc.perform(get("/about").with(as(role)))
                .andReturn().getResponse().getContentAsString();

        String bar = body.substring(0, body.indexOf("<details id=\"nav-account\""));
        String menu = body.substring(body.indexOf("</summary>"));
        assertThat(bar).contains("<a href=\"/about\" class=\"font-medium text-stone-900\" aria-current=\"page\">About</a>");
        assertThat(menu).doesNotContain("href=\"/about\"");
    }

    // A user's menu starts with Top up
    @Test
    void userMenuStartsWithTopUp() throws Exception {
        when(userRepository.findByAuth0Id(anyString()))
                .thenReturn(Optional.of(new User(1L, "auth0|alice", "alice", "alice@example.com", 1000)));
        String body = mvc.perform(get("/about").with(as(AccountRoleResolver.ROLE_USER)))
                .andReturn().getResponse().getContentAsString();

        String menu = body.substring(body.indexOf("</summary>"));
        assertThat(menu.indexOf("<a ")).isEqualTo(menu.indexOf("<a href=\"/profile#top-up\""));
    }
}
