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

    @Enumerated(EnumType.STRING)
    private PieVisibility visibility = PieVisibility.PRIVATE;

    // The public pie this one was copied from, if any. A plain id rather than a relation: the copy is a
    // snapshot, so nothing needs loading from the original, and the database sets it to null if the original is deleted.
    @Column(name = "copied_from_pie_id")
    private Long copiedFromPieId;

    // When the pie was last made public; null while it has never been shared
    private Instant sharedAt;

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
