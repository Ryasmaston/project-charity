package com.example.project_charity.repository;

import com.example.project_charity.model.Transaction;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TransactionRepository extends CrudRepository<Transaction, Long> {

    // A user's donations, newest first, with each charity loaded in the same query (LEFT: a charity that left is null)
    @Query("""
            SELECT t FROM Transaction t LEFT JOIN FETCH t.charity
            WHERE t.user.id = :userId
            ORDER BY t.createdAt DESC
            """)
    List<Transaction> findByUserIdOrderByCreatedAtDesc(@Param("userId") Long userId);

    // A charity's donations, newest first, with each donor loaded in the same query (the charity dashboard)
    @Query("""
            SELECT t FROM Transaction t LEFT JOIN FETCH t.user
            WHERE t.charity.id = :charityId
            ORDER BY t.createdAt DESC
            """)
    List<Transaction> findByCharityIdOrderByCreatedAtDesc(@Param("charityId") Long charityId);

    // What a user has given that Gift Aid can be claimed on, in pence (0 if nothing)
    @Query("SELECT COALESCE(SUM(t.amountPence), 0) FROM Transaction t WHERE t.user.id = :userId AND t.giftAid = true")
    long giftAidEligiblePence(@Param("userId") Long userId);
}
