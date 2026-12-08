package com.example.project_charity.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class TransactionTest {

    @Mock
    private User user;

    @Mock
    private Charity charity;

    @Test
    void constructorSetsUserCharityAndAmount() {
        Transaction transaction = new Transaction(user, charity, 25);

        assertThat(transaction.getUser()).isSameAs(user);
        assertThat(transaction.getCharity()).isSameAs(charity);
        assertThat(transaction.getPointsAmount()).isEqualTo(25);
    }

    @Test
    void constructorSetsCreatedAtToNow() {
        Instant before = Instant.now();

        Transaction transaction = new Transaction(user, charity, 25);

        Instant after = Instant.now();
        assertThat(transaction.getCreatedAt()).isBetween(before, after);
    }

    @Test
    void newTransactionHasNoIdUntilSaved() {
        Transaction transaction = new Transaction(user, charity, 25);

        assertThat(transaction.getId()).isNull();
    }
}
