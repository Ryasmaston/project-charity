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
        user.setBalancePence(100);

        charity = new Charity();
        charity.setId(2L);
        charity.setRaisedPence(50);
    }

    @Test
    void donateMovesMoneyAndSavesTransaction() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        Transaction result = transactionService.donate(1L, 2L, 30);

        assertThat(user.getBalancePence()).isEqualTo(70);
        assertThat(charity.getRaisedPence()).isEqualTo(80);
        assertThat(result.getUser()).isEqualTo(user);
        assertThat(result.getCharity()).isEqualTo(charity);
        assertThat(result.getAmountPence()).isEqualTo(30);
        assertThat(result.getCreatedAt()).isNotNull();
        verify(transactionRepository).save(any(Transaction.class));
    }

    @Test
    void donateAllowsGivingEntireBalance() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        transactionService.donate(1L, 2L, 100);

        assertThat(user.getBalancePence()).isZero();
        assertThat(charity.getRaisedPence()).isEqualTo(150);
    }

    @Test
    void donateWithNotEnoughFundsThrowsAndLeavesBalancesUnchanged() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));

        assertThatThrownBy(() -> transactionService.donate(1L, 2L, 101))
                .isInstanceOf(InsufficientFundsException.class)
                .hasMessage("Not enough funds");

        assertThat(user.getBalancePence()).isEqualTo(100);
        assertThat(charity.getRaisedPence()).isEqualTo(50);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void donateZeroPenceThrows() {
        assertThatThrownBy(() -> transactionService.donate(1L, 2L, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be positive");

        verifyNoInteractions(userRepository, charityRepository, transactionRepository);
    }

    @Test
    void donateNegativePenceThrows() {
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

        assertThat(user.getBalancePence()).isEqualTo(100);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void donateFromUserWithNullBalanceThrowsNotEnoughFunds() {
        user.setBalancePence(null);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));

        assertThatThrownBy(() -> transactionService.donate(1L, 2L, 10))
                .isInstanceOf(InsufficientFundsException.class);

        verify(transactionRepository, never()).save(any());
    }

    @Test
    void donateToCharityWithNullBalanceStartsFromZero() {
        charity.setRaisedPence(null);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        transactionService.donate(1L, 2L, 30);

        assertThat(charity.getRaisedPence()).isEqualTo(30);
    }

    @Test
    void donationsByReturnsUsersTransactionsFromRepository() {
        Transaction transaction = new Transaction(user, charity, 30);
        when(transactionRepository.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(transaction));

        assertThat(transactionService.donationsBy(1L)).containsExactly(transaction);
    }

    // ----- Donation messages (spec 10) -----

    @Test
    void donateSavesTheMessage() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        Transaction result = transactionService.donate(1L, 2L, 30, "  Keep up the good work!  ");

        assertThat(result.getMessage()).isEqualTo("Keep up the good work!");
    }

    @Test
    void donateWithBlankMessageSavesNoMessage() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(transactionService.donate(1L, 2L, 30, "   ").getMessage()).isNull();
    }

    @Test
    void donateWithoutMessageSavesNoMessage() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(transactionService.donate(1L, 2L, 30).getMessage()).isNull();
    }

    @Test
    void donateAllowsA255CharacterMessage() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(transactionService.donate(1L, 2L, 30, "a".repeat(255)).getMessage()).hasSize(255);
    }

    @Test
    void donateRejectsAMessageOver255Characters() {
        assertThatThrownBy(() -> transactionService.donate(1L, 2L, 30, "a".repeat(256)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(user.getBalancePence()).isEqualTo(100);
        verify(transactionRepository, never()).save(any());
    }

    // ----- Anonymous donations -----

    @Test
    void donateCanBeAnonymous() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        Transaction result = transactionService.donate(1L, 2L, 30, null, true);

        assertThat(result.isAnonymous()).isTrue();
        // still recorded against the user, so it shows in their own history and balance
        assertThat(result.getUser()).isEqualTo(user);
        assertThat(user.getBalancePence()).isEqualTo(70);
    }

    @Test
    void donationsAreNotAnonymousByDefault() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(transactionService.donate(1L, 2L, 30).isAnonymous()).isFalse();
        assertThat(transactionService.donate(1L, 2L, 30, "hi").isAnonymous()).isFalse();
    }

    @Test
    void donationsAreMarkedForGiftAidOnlyWhenDeclaredAndNotAnonymous() {
        user.setGiftAidDeclaredAt(java.time.Instant.parse("2026-01-01T00:00:00Z"));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(charityRepository.findById(2L)).thenReturn(Optional.of(charity));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(transactionService.donate(1L, 2L, 10, null, false).isGiftAid()).isTrue();
        assertThat(transactionService.donate(1L, 2L, 10, null, true).isGiftAid()).isFalse();
    }
}
