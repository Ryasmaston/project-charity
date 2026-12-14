package com.example.project_charity.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

// The last logo lookup for a charity on the register (CharityLogoService), found or not
@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "charity_logos")
public class CharityLogo {

    public enum Status { FOUND, NONE, FAILED }

    @Id
    @Column(name = "registered_number")
    private Long registeredNumber;

    // A plain byte[] (BYTEA): @Lob would make Hibernate expect a Postgres large object (oid) instead
    private byte[] image;

    @Column(name = "content_type")
    private String contentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;
}
