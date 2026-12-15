package com.example.project_charity.controller;

import com.example.project_charity.config.SecurityConfig;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The About page, and its link at the top of the account menu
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

    // Every account type gets About at the top of its menu, highlighted while on /about
    @ParameterizedTest
    @ValueSource(strings = {AccountRoleResolver.ROLE_USER, AccountRoleResolver.ROLE_CHARITY})
    void accountMenuStartsWithAboutHighlighted(String role) throws Exception {
        String body = mvc.perform(get("/about").with(as(role)))
                .andReturn().getResponse().getContentAsString();

        String menu = body.substring(body.indexOf("</summary>"));
        assertThat(menu.indexOf("<a ")).isEqualTo(menu.indexOf("<a href=\"/about\""));
        assertThat(menu).contains("<a href=\"/about\" class=\"block rounded-md px-3 py-2 font-medium text-stone-900 hover:bg-stone-100\""
                + " aria-current=\"page\">About</a>");
    }
}
