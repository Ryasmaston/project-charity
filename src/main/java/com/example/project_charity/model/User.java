package com.example.project_charity.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@NoArgsConstructor
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "auth0_id", columnDefinition = "TEXT")
    private String auth0Id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    @Column(nullable = false, unique = true, length = 100)
    private String email;

    // Balance in pence (GBP). The column is still called points from before the site used money.
    @Column(name = "points")
    private Integer balancePence;

    // When the user declared they're a UK taxpayer for Gift Aid. Null means no declaration.
    @Column(name = "gift_aid_declared_at")
    private Instant giftAidDeclaredAt;

    public User(Long id, String auth0Id, String username, String email, Integer balancePence) {
        this(auth0Id, username, email, balancePence);
        this.id = id;
    }

    public User(String auth0Id, String username, String email, Integer balancePence) {
        this.auth0Id = auth0Id;
        this.username = username;
        this.email = email;
        this.balancePence = balancePence;
    }
}
