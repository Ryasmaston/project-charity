package com.example.project_charity.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@Entity
@Table(name = "pies")
public class Pie {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    private String name;

    // The column's DEFAULT now() isn't used because Hibernate inserts the field's value, so set it here
    @CreationTimestamp
    private Instant createdAt;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    //Above annotations prevent infinite loops (remember bug in acebook legacy)
    @OneToMany(mappedBy = "pie", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id") // keep slices in the order they were added
    private List<PieSlice> slices = new ArrayList<>();
}
