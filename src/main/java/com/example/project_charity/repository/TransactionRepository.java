package com.example.project_charity.repository;

import com.example.project_charity.model.Transaction;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface TransactionRepository extends CrudRepository<Transaction, Long> {
    List<Transaction> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Transaction> findByCharityIdOrderByCreatedAtDesc(Long charityId);

    // Per-charity totals for donations in (from, to]. Charities with no donations in the window are left out.
    @Query("""
            SELECT new com.example.project_charity.repository.CharityWindowTotals(
                c.id, c.name, SUM(t.pointsAmount), COUNT(DISTINCT t.user.id), COUNT(t))
            FROM Transaction t JOIN t.charity c
            WHERE t.createdAt > :from AND t.createdAt <= :to
            GROUP BY c.id, c.name
            """)
    List<CharityWindowTotals> totalsBetween(@Param("from") Instant from, @Param("to") Instant to);
}
