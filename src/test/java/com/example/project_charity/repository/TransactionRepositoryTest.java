package com.example.project_charity.repository;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Runs against the real project-charity-test Postgres database (Flyway migrations included).
// Each test is rolled back afterwards, so nothing is left behind.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class TransactionRepositoryTest {

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestEntityManager entityManager;

    private User alice;
    private User bob;
    private Charity charity;
    private Charity otherCharity;

    @BeforeEach
    void setUp() {
        alice = insertUser("alice");
        bob = insertUser("bob");
        charity = insertCharity("Save the Bees");
        otherCharity = insertCharity("Ocean Cleanup");
    }

    // UserRepository.totalGivenPence: a user's lifetime giving, for their giver tier
    @Test
    void totalGivenPenceSumsOnlyThatUsersDonations() {
        transactionRepository.save(new Transaction(alice, charity, 1250));
        transactionRepository.save(new Transaction(alice, otherCharity, 750));
        transactionRepository.save(new Transaction(bob, charity, 9999));
        entityManager.flush();

        assertThat(userRepository.totalGivenPence(alice.getId())).isEqualTo(2000);
        assertThat(userRepository.totalGivenPence(bob.getId())).isEqualTo(9999);
    }

    // TransactionService.giftAidEligiblePence: only that user's donations marked for Gift Aid
    @Test
    void giftAidEligiblePenceSumsOnlyThatUsersGiftAidedDonations() {
        Transaction giftAided = new Transaction(alice, charity, 2000);
        giftAided.setGiftAid(true);
        transactionRepository.save(giftAided);
        transactionRepository.save(new Transaction(alice, otherCharity, 5000));
        Transaction bobs = new Transaction(bob, charity, 9999);
        bobs.setGiftAid(true);
        transactionRepository.save(bobs);
        entityManager.flush();

        assertThat(transactionRepository.giftAidEligiblePence(alice.getId())).isEqualTo(2000);
        assertThat(transactionRepository.giftAidEligiblePence(insertUser("carol").getId())).isZero();
    }

    @Test
    void totalGivenPenceIsZeroWithNoDonations() {
        assertThat(userRepository.totalGivenPence(alice.getId())).isZero();
    }

    @Test
    void savePersistsTransaction() {
        Transaction saved = transactionRepository.save(new Transaction(alice, charity, 30));
        entityManager.flush();
        entityManager.clear();

        Transaction found = transactionRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getUser().getId()).isEqualTo(alice.getId());
        assertThat(found.getCharity().getId()).isEqualTo(charity.getId());
        assertThat(found.getAmountPence()).isEqualTo(30);
        assertThat(found.getCreatedAt()).isNotNull();
    }

    @Test
    void savePersistsTheAnonymousFlag() {
        Transaction saved = transactionRepository.save(new Transaction(alice, charity, 30, null, true));
        Transaction named = transactionRepository.save(new Transaction(alice, charity, 30));
        entityManager.flush();
        entityManager.clear();

        assertThat(transactionRepository.findById(saved.getId()).orElseThrow().isAnonymous()).isTrue();
        assertThat(transactionRepository.findById(named.getId()).orElseThrow().isAnonymous()).isFalse();
    }

    @Test
    void savePersistsTheDonationMessage() {
        String message = "m".repeat(255);
        Transaction saved = transactionRepository.save(new Transaction(alice, charity, 30, message));
        entityManager.flush();
        entityManager.clear();

        assertThat(transactionRepository.findById(saved.getId()).orElseThrow().getMessage()).isEqualTo(message);
    }

    @Test
    void findByUserIdReturnsOnlyThatUsersTransactionsNewestFirst() {
        Transaction older = saveAt(alice, charity, 10, "2026-12-01T10:00:00Z");
        Transaction newer = saveAt(alice, otherCharity, 20, "2026-12-02T10:00:00Z");
        saveAt(bob, charity, 99, "2026-12-03T10:00:00Z");

        List<Transaction> result = transactionRepository.findByUserIdOrderByCreatedAtDesc(alice.getId());

        assertThat(result).extracting(Transaction::getId)
                .containsExactly(newer.getId(), older.getId());
    }

    @Test
    void findByCharityIdReturnsOnlyThatCharitysTransactionsNewestFirst() {
        Transaction older = saveAt(alice, charity, 10, "2026-12-01T10:00:00Z");
        Transaction newer = saveAt(bob, charity, 20, "2026-12-02T10:00:00Z");
        saveAt(alice, otherCharity, 99, "2026-12-03T10:00:00Z");

        List<Transaction> result = transactionRepository.findByCharityIdOrderByCreatedAtDesc(charity.getId());

        assertThat(result).extracting(Transaction::getId)
                .containsExactly(newer.getId(), older.getId());
    }

    @Test
    void findByUserIdReturnsEmptyListWhenNoTransactions() {
        assertThat(transactionRepository.findByUserIdOrderByCreatedAtDesc(alice.getId())).isEmpty();
    }

    private Transaction saveAt(User user, Charity charity, int amount, String createdAt) {
        Transaction transaction = new Transaction(user, charity, amount);
        transaction.setCreatedAt(Instant.parse(createdAt));
        return transactionRepository.save(transaction);
    }

    // The User and Charity entities don't map username/email/name yet, but those columns are NOT NULL,
    // so rows are inserted with SQL and then loaded as entities. Swap this for
    // entityManager.persist(...) once the entities have those fields.
    private User insertUser(String username) {
        Long id = ((Number) entityManager.getEntityManager()
                .createNativeQuery("INSERT INTO users (username, email, points) VALUES (?, ?, 100) RETURNING id")
                .setParameter(1, username)
                .setParameter(2, username + "@example.com")
                .getSingleResult()).longValue();
        return entityManager.find(User.class, id);
    }

    private Charity insertCharity(String name) {
        Long id = ((Number) entityManager.getEntityManager()
                .createNativeQuery("INSERT INTO charities (name, points) VALUES (?, 0) RETURNING id")
                .setParameter(1, name)
                .getSingleResult()).longValue();
        return entityManager.find(Charity.class, id);
    }
}
