package com.example.project_charity.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@Entity
@Table(name = "charities")
public class Charity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "auth0_id")
    private String auth0Id;

    // Not unique: registered charity names repeat
    @Column(nullable = false)
    private String name;

    // Charity Commission registered number; null only for dev-seeded demo charities
    @Column(name = "charity_number", unique = true)
    private Long charityNumber;

    // From the daily register extract (RegisterExtractImporter)
    @Column(name = "latest_income")
    private Long latestIncome;

    // Total raised in pence (GBP). The column is still called points from before the site used money.
    @Column(name = "points")
    private Integer raisedPence;

    // Social media on the charity page, set from the dashboard. A null facebookUrl means "use the Facebook link on
    // the charity's website, if there is one"; showFacebook hides Facebook either way.
    @Column(name = "facebook_url")
    private String facebookUrl;

    @Column(name = "show_facebook", nullable = false)
    private boolean showFacebook = true;

    // A Curator.io published feed id, for the charity's other social networks
    @Column(name = "curator_feed_id")
    private String curatorFeedId;

    // The name for display: the register's block capitals in title case (CharityNames). The column keeps the raw name.
    public String getName() {
        return CharityNames.display(name);
    }

    // For the charity's circle; JSON includes it, so the home page's cards never work out initials themselves
    public String getInitials() {
        return CharityInitials.of(name);
    }

    public Charity(String auth0Id, String name, Integer raisedPence) {
        this.auth0Id = auth0Id;
        this.name = name;
        this.raisedPence = raisedPence;
    }

    public Charity(String auth0Id, String name, Long charityNumber, Integer raisedPence) {
        this(auth0Id, name, raisedPence);
        this.charityNumber = charityNumber;
    }
}
