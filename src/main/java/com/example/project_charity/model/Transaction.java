package com.example.project_charity.model;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;
import java.time.LocalDateTime;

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

    private Integer pointsAmount;
    private Instant createdAt;

    public Transaction() {}

    public Transaction(User user, Charity charity, Integer pointsAmount) {
        this.user = user;
        this.charity = charity;
        this.pointsAmount = pointsAmount;
        this.createdAt = Instant.now();
    }
}