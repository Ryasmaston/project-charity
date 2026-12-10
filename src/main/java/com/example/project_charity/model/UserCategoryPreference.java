package com.example.project_charity.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "user_category_preferences")
public class UserCategoryPreference {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "preference_type", nullable = false, length = 10)
    private PreferenceType preferenceType;

    // A classification code for WHAT/WHO, an area name for WHERE
    @Column(nullable = false, length = 100)
    private String value;

    public UserCategoryPreference(Long userId, PreferenceType preferenceType, String value) {
        this.userId = userId;
        this.preferenceType = preferenceType;
        this.value = value;
    }
}
