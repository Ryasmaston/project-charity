package com.example.project_charity.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

@Data
@NoArgsConstructor
@Entity
@Table(name = "pie_slices")
public class PieSlice {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @ManyToOne
    @JoinColumn(name = "pie_id")
    private Pie pie;

    @ManyToOne
    @JoinColumn(name = "charity_id")
    private Charity charity;

    private Integer percentage;

    public PieSlice(Pie pie, Charity charity, Integer percentage) {
        this.pie = pie;
        this.charity = charity;
        this.percentage = percentage;
    }
}
