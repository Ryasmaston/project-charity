package com.example.project_charity.repository;

import com.example.project_charity.model.Charity;
import org.springframework.data.repository.CrudRepository;

public interface CharityRepository extends CrudRepository<Charity, Long> {
}
