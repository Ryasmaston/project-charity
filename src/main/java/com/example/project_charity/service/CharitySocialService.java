package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

/** What the "Latest posts" section of a charity page shows. */
@Service
public class CharitySocialService {

    private final CharityRepository charityRepository;
    private final FacebookPageFinder facebookPageFinder;

    public CharitySocialService(CharityRepository charityRepository, FacebookPageFinder facebookPageFinder) {
        this.charityRepository = charityRepository;
        this.facebookPageFinder = facebookPageFinder;
    }

    /** facebookUrl and its plugin URL, and curatorFeedId: each null when there's nothing to show. */
    public record SocialFeed(String facebookUrl, String facebookPluginUrl, String curatorFeedId) {
        public boolean isEmpty() {
            return facebookUrl == null && curatorFeedId == null;
        }
    }

    /**
     * A charity's own settings (from the dashboard) win. Without them, Facebook comes from the website on its
     * register entry, so charities without an account here still show their posts.
     */
    public SocialFeed feedFor(long registeredNumber, String website) {
        Optional<Charity> account = charityRepository.findByCharityNumber(registeredNumber);

        Optional<String> facebook = Optional.empty();
        if (account.map(Charity::isShowFacebook).orElse(true)) {
            String chosen = account.map(Charity::getFacebookUrl).orElse(null);
            facebook = chosen != null ? Optional.of(chosen) : facebookPageFinder.find(website);
        }
        String curatorFeedId = account.map(Charity::getCuratorFeedId).orElse(null);

        return new SocialFeed(facebook.orElse(null), facebook.map(SocialLinks::facebookPluginUrl).orElse(null),
                curatorFeedId);
    }
}
