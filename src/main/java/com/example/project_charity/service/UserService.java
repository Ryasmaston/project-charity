package com.example.project_charity.service;

import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
@RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;

    @Transactional
    //This method is temporarily here until types are added to transactions
    //It will be moved to TransactionService after that change, post MVP
    public User topUp(Long userId, int amountPence) {

        if (amountPence <= 0) throw new IllegalArgumentException("Amount must be positive");
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        user.setBalancePence(user.getBalancePence() + amountPence);
        return user;
    }
}
