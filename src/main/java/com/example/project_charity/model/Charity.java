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

    @Column(nullable = false, unique = true, length = 50)
    private String name;

    private Integer points;

    public Charity(String auth0Id, String name, Integer points) {
        this.auth0Id = auth0Id;
        this.name = name;
        this.points = points;
    }
}
