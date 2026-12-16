package com.example.project_charity.model;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "TRANSACTIONS")
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne
    @JoinColumn(name = "charity_id")
    private Charity charity;

    // In pence (GBP). The column is still called points_amount from before the site used money.
    @Column(name = "points_amount")
    private Integer amountPence;
    private Instant createdAt;

    // Optional note from the donor, shown wherever the donation is listed
    @Column(length = 255)
    private String message;

    // Anonymous donations hide the donor's name from the charity
    @Column(nullable = false)
    private boolean anonymous;

    // Gift Aid can be claimed on it: the donor had declared and it isn't anonymous. Fixed when the donation is made.
    @Column(name = "gift_aid", nullable = false)
    private boolean giftAid;

    public Transaction() {}

    public Transaction(User user, Charity charity, Integer amountPence) {
        this(user, charity, amountPence, null);
    }

    public Transaction(User user, Charity charity, Integer amountPence, String message) {
        this(user, charity, amountPence, message, false);
    }

    public Transaction(User user, Charity charity, Integer amountPence, String message, boolean anonymous) {
        this.user = user;
        this.charity = charity;
        this.amountPence = amountPence;
        this.message = message;
        this.anonymous = anonymous;
        this.createdAt = Instant.now();
    }
}