package com.example.project_charity.repository;

import com.example.project_charity.model.Transaction;
import org.springframework.data.repository.CrudRepository;

import java.util.List;

public interface TransactionRepository extends CrudRepository<Transaction, Long> {
    List<Transaction> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Transaction> findByCharityIdOrderByCreatedAtDesc(Long charityId);
}
