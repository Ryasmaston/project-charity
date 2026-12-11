package com.example.project_charity.repository;

import com.example.project_charity.model.Charity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CharityRepository extends JpaRepository<Charity, Long> {
    boolean existsByName(String name);

    Optional<Charity> findByName(String name);

    Optional<Charity> findByAuth0Id(String auth0Id);

    boolean existsByCharityNumber(Long charityNumber);

    Optional<Charity> findByCharityNumber(Long charityNumber);
}
