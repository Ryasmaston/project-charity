package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.TransactionRepository;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CharityRepository charityRepository;

    @InjectMocks
    private TransactionService transactionService;

    private User user;
    private Charity charity;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setPoints(100);

        charity = new Charity();
        charity.setId(2L);
        charity.setPoints(50);
    }

    @Test
    void donateMovesPointsAndSavesTransaction() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        Transaction result = transactionService.donate(1L, 2L, 30);

        assertThat(user.getPoints()).isEqualTo(70);
        assertThat(charity.getPoints()).isEqualTo(80);
        assertThat(result.getUser()).isEqualTo(user);
        assertThat(result.getCharity()).isEqualTo(charity);
        assertThat(result.getPointsAmount()).isEqualTo(30);
        assertThat(result.getCreatedAt()).isNotNull();
        verify(transactionRepository).save(any(Transaction.class));
    }

    @Test
    void donateAllowsGivingEntireBalance() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        transactionService.donate(1L, 2L, 100);

        assertThat(user.getPoints()).isZero();
        assertThat(charity.getPoints()).isEqualTo(150);
    }

    @Test
    void donateWithNotEnoughPointsThrowsAndLeavesBalancesUnchanged() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));

        assertThatThrownBy(() -> transactionService.donate(1L, 2L, 101))
                .isInstanceOf(InsufficientPointsException.class)
                .hasMessage("Not enough points");

        assertThat(user.getPoints()).isEqualTo(100);
        assertThat(charity.getPoints()).isEqualTo(50);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void donateZeroPointsThrows() {
        assertThatThrownBy(() -> transactionService.donate(1L, 2L, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be positive");

        verifyNoInteractions(userRepository, charityRepository, transactionRepository);
    }

    @Test
    void donateNegativePointsThrows() {
        assertThatThrownBy(() -> transactionService.donate(1L, 2L, -10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be positive");

        verifyNoInteractions(userRepository, charityRepository, transactionRepository);
    }

    @Test
    void donateToUnknownUserThrows() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.donate(99L, 2L, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("User not found: 99");

        verify(transactionRepository, never()).save(any());
    }

    @Test
    void donateToUnknownCharityThrows() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.donate(1L, 99L, 10))
                .isInstanceOf(CharityNotFoundException.class)
                .hasMessage("Charity not found: 99");

        assertThat(user.getPoints()).isEqualTo(100);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void donateFromUserWithNullPointsThrowsNotEnoughPoints() {
        user.setPoints(null);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));

        assertThatThrownBy(() -> transactionService.donate(1L, 2L, 10))
                .isInstanceOf(InsufficientPointsException.class);

        verify(transactionRepository, never()).save(any());
    }

    @Test
    void donateToCharityWithNullPointsStartsFromZero() {
        charity.setPoints(null);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        transactionService.donate(1L, 2L, 30);

        assertThat(charity.getPoints()).isEqualTo(30);
    }

    @Test
    void donationsByReturnsUsersTransactionsFromRepository() {
        Transaction transaction = new Transaction(user, charity, 30);
        when(transactionRepository.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(transaction));

        assertThat(transactionService.donationsBy(1L)).containsExactly(transaction);
    }
}
