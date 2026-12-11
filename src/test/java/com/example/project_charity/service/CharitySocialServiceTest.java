package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.service.CharitySocialService.SocialFeed;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CharitySocialServiceTest {

    private static final String WEBSITE = "https://www.oxfam.org.uk";
    private static final String FOUND = "https://www.facebook.com/oxfamgb";

    private final CharityRepository charityRepository = mock(CharityRepository.class);
    private final FacebookPageFinder finder = mock(FacebookPageFinder.class);
    private final CharitySocialService service = new CharitySocialService(charityRepository, finder);

    private Charity account() {
        Charity oxfam = new Charity("auth0|oxfam", "Oxfam GB", 202918L, 0);
        when(charityRepository.findByCharityNumber(202918L)).thenReturn(Optional.of(oxfam));
        return oxfam;
    }

    @Test
    void charitiesWithoutAnAccountShowTheFacebookPageOnTheirWebsite() {
        when(finder.find(WEBSITE)).thenReturn(Optional.of(FOUND));

        SocialFeed feed = service.feedFor(202918, WEBSITE);

        assertThat(feed.facebookUrl()).isEqualTo(FOUND);
        assertThat(feed.facebookPluginUrl()).isEqualTo(SocialLinks.facebookPluginUrl(FOUND));
        assertThat(feed.curatorFeedId()).isNull();
        assertThat(feed.isEmpty()).isFalse();
    }

    @Test
    void nothingToShowWhenTheWebsiteHasNoFacebookPage() {
        when(finder.find(WEBSITE)).thenReturn(Optional.empty());

        assertThat(service.feedFor(202918, WEBSITE).isEmpty()).isTrue();
    }

    @Test
    void aFacebookLinkSetOnTheDashboardWins() {
        account().setFacebookUrl("https://www.facebook.com/oxfamcampaigns");

        SocialFeed feed = service.feedFor(202918, WEBSITE);

        assertThat(feed.facebookUrl()).isEqualTo("https://www.facebook.com/oxfamcampaigns");
        verify(finder, never()).find(any());
    }

    @Test
    void anAccountWithoutAFacebookLinkStillUsesItsWebsite() {
        account();
        when(finder.find(WEBSITE)).thenReturn(Optional.of(FOUND));

        assertThat(service.feedFor(202918, WEBSITE).facebookUrl()).isEqualTo(FOUND);
    }

    @Test
    void charitiesCanHideFacebook() {
        Charity oxfam = account();
        oxfam.setFacebookUrl("https://www.facebook.com/oxfamcampaigns");
        oxfam.setShowFacebook(false);
        oxfam.setCuratorFeedId("abc-123");

        SocialFeed feed = service.feedFor(202918, WEBSITE);

        assertThat(feed.facebookUrl()).isNull();
        assertThat(feed.facebookPluginUrl()).isNull();
        assertThat(feed.curatorFeedId()).isEqualTo("abc-123");
        verify(finder, never()).find(any());
    }
}
