package com.example.project_charity.repository;

import com.example.project_charity.model.User;
import org.springframework.data.repository.CrudRepository;

public interface UserRepository extends CrudRepository<User, Long> {
}
