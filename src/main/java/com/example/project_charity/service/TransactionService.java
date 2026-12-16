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

    public static final int MAX_MESSAGE_LENGTH = 255;

    @Transactional
    public Transaction donate(Long userId, Long charityId, int amountPence) {
        return donate(userId, charityId, amountPence, null);
    }

    @Transactional
    public Transaction donate(Long userId, Long charityId, int amountPence, String message) {
        return donate(userId, charityId, amountPence, message, false);
    }

    // message is optional: blank means none. anonymous hides the donor's name from the charity
    @Transactional
    public Transaction donate(Long userId, Long charityId, int amountPence, String message, boolean anonymous) {
        String note = message == null || message.isBlank() ? null : message.trim();
        if (note != null && note.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("Message must be at most " + MAX_MESSAGE_LENGTH + " characters");
        }
        // check balance, move money, save the Transaction
        if (amountPence <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        Charity charity = charityRepository.findById(charityId)
                .orElseThrow(() -> new CharityNotFoundException("Charity not found: " + charityId));
        // balance columns are nullable: treat a missing balance as 0
        int userBalance = user.getBalancePence() == null ? 0 : user.getBalancePence();
        int charityBalance = charity.getRaisedPence() == null ? 0 : charity.getRaisedPence();

        if (amountPence <= userBalance) {
            user.setBalancePence(userBalance - amountPence);
            charity.setRaisedPence(charityBalance + amountPence);
            Transaction donation = new Transaction(user, charity, amountPence, note, anonymous);
            donation.setGiftAid(user.getGiftAidDeclaredAt() != null && !anonymous);
            return transactionRepository.save(donation);
        }
        else {
            throw new InsufficientFundsException("Not enough funds");
        }
    }

    // A user's donations, newest first
    public List<Transaction> donationsBy(Long userId) {
        return transactionRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    // What a user has given that Gift Aid can be claimed on, in pence: summed in the database, not by loading
    // every donation
    public long giftAidEligiblePence(Long userId) {
        return transactionRepository.giftAidEligiblePence(userId);
    }
}
