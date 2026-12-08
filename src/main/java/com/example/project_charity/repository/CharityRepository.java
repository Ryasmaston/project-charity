package com.example.project_charity.repository;

import com.example.project_charity.model.Charity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CharityRepository extends JpaRepository<Charity, Long> {
    boolean existsByName(String name);
}