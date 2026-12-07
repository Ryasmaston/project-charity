package com.example.project_charity.model;

import jakarta.persistence.*;
import lombok.Data;

@Data
@Entity
@Table(name = "CHARITIES")
public class Charity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Integer points;
}
