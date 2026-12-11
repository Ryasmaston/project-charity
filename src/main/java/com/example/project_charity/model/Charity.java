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
