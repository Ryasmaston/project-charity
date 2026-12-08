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
                .orElseThrow(() -> new IllegalArgumentException("Charity not found: " + charityId));
        int userBalance = user.getPoints();
        int charityBalance = charity.getPoints();


        if (pointsAmount <= userBalance) {
            user.setPoints(userBalance - pointsAmount);
            charity.setPoints(charityBalance + pointsAmount);
            return transactionRepository.save(new Transaction(user, charity, pointsAmount));
        }
        else {
            throw new IllegalArgumentException("Not enough points");
        }
    }
}