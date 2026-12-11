package com.example.project_charity.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

// A charity a user has saved from its page
@Data
@NoArgsConstructor
@Entity
@Table(name = "saved_charities")
public class SavedCharity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne(optional = false)
    @JoinColumn(name = "charity_id")
    private Charity charity;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public SavedCharity(User user, Charity charity) {
        this.user = user;
        this.charity = charity;
        this.createdAt = Instant.now();
    }
}
