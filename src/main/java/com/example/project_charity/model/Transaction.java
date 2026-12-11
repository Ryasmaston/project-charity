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

    public Transaction() {}

    public Transaction(User user, Charity charity, Integer amountPence) {
        this.user = user;
        this.charity = charity;
        this.amountPence = amountPence;
        this.createdAt = Instant.now();
    }
}