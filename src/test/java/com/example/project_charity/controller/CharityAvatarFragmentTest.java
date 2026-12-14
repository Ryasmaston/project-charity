package com.example.project_charity.controller;

import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresolver.StringTemplateResolver;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** fragments/charity-avatar.html on its own: the rounded square with a charity's initials and, given its number, its logo. */
class CharityAvatarFragmentTest {

    private final SpringTemplateEngine engine = new SpringTemplateEngine();

    CharityAvatarFragmentTest() {
        ClassLoaderTemplateResolver files = new ClassLoaderTemplateResolver();
        files.setPrefix("templates/");
        files.setSuffix(".html");
        files.setCheckExistence(true);
        files.setOrder(1);
        // Anything that isn't a template file is the calling markup itself
        StringTemplateResolver markup = new StringTemplateResolver();
        markup.setOrder(2);
        engine.setTemplateResolvers(Set.of(files, markup));
    }

    private String avatar(String arguments) {
        return engine.process("<span th:replace=\"~{fragments/charity-avatar :: avatar(" + arguments + ")}\"></span>",
                new Context());
    }

    @Test
    void showsTheLogoOverTheInitialsForACharityWithANumber() {
        assertThat(avatar("'OX', 202918, 'h-8 w-8'"))
                .contains("<span>OX</span>")
                .contains("<img src=\"/charities/202918/logo\" alt=\"\" loading=\"lazy\"")
                // Failed loads are retried by static/js/charity-avatar.js, which finds logos by this marker
                .contains("data-charity-logo")
                .doesNotContain("onerror");
    }

    @Test
    void isARoundedSquareWithTheLogoFillingItEdgeToEdge() {
        assertThat(avatar("'OX', 202918, 'h-8 w-8 rounded-lg'"))
                // The caller's size classes give the rounding; the fragment never makes a circle
                .contains("class=\"relative grid shrink-0 place-items-center overflow-hidden bg-emerald-50 font-semibold text-emerald-700 h-8 w-8 rounded-lg\"")
                // No padding, so square icons reach the corners; a faint inset ring so white logos show on the cream page
                .contains("class=\"absolute inset-0 h-full w-full rounded-[inherit] bg-white object-contain ring-1 ring-black/5 ring-inset\"")
                .doesNotContain("border-stone-200")
                .doesNotContain("rounded-full");
    }

    @Test
    void showsOnlyTheInitialsWithoutANumber() {
        assertThat(avatar("'OX', null, 'h-8 w-8'"))
                .contains("<span>OX</span>")
                .doesNotContain("<img");
    }
}
