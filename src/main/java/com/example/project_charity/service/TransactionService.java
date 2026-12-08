package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.TransactionRepository;
import com.example.project_charity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor   // Lombok: constructor injection for the final fields
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final CharityRepository charityRepository;

    @Transactional
    public Transaction donate(Long userId, Long charityId, int pointsAmount) {
        // check balance, move points, save the Transaction
        if (pointsAmount <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        Charity charity = charityRepository.findById(charityId)
                .orElseThrow(() -> new CharityNotFoundException("Charity not found: " + charityId));
        // points columns are nullable: treat a missing balance as 0
        int userBalance = user.getPoints() == null ? 0 : user.getPoints();
        int charityBalance = charity.getPoints() == null ? 0 : charity.getPoints();

        if (pointsAmount <= userBalance) {
            user.setPoints(userBalance - pointsAmount);
            charity.setPoints(charityBalance + pointsAmount);
            return transactionRepository.save(new Transaction(user, charity, pointsAmount));
        }
        else {
            throw new InsufficientPointsException("Not enough points");
        }
    }

    // A user's donations, newest first
    public List<Transaction> donationsBy(Long userId) {
        return transactionRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }
}
