package com.example.project_charity.repository;

import com.example.project_charity.model.CharityLogo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface CharityLogoRepository extends JpaRepository<CharityLogo, Long> {

    // From the nightly market import (charity_contact_web in the register extract)
    @Query(value = "SELECT website FROM charity_market_data WHERE registered_number = :registeredNumber",
            nativeQuery = true)
    Optional<String> findWebsite(long registeredNumber);
}
