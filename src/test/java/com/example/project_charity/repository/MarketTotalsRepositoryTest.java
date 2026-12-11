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

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

// Tests the per-charity window totals used by the market views, against the real
// project-charity-test Postgres database. Each test is rolled back afterwards.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class MarketTotalsRepositoryTest {

    // Windows are built the same way MarketService builds them
    private static final Instant NOW = Instant.parse("2026-12-09T12:00:00Z");
    private static final Instant WEEK_AGO = NOW.minus(Duration.ofDays(7));
    private static final Instant TWO_WEEKS_AGO = NOW.minus(Duration.ofDays(14));

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TestEntityManager entityManager;

    private User alice;
    private User bob;
    private Charity charity;
    private Charity otherCharity;

    @BeforeEach
    void setUp() {
        alice = insertUser("market_alice");
        bob = insertUser("market_bob");
        charity = insertCharity("Market Test Bees");
        otherCharity = insertCharity("Market Test Ocean");
    }

    @Test
    void totalsBetweenSumsPenceCountsDistinctDonorsAndDonations() {
        saveAt(alice, charity, 10, NOW.minus(Duration.ofDays(1)));
        saveAt(alice, charity, 20, NOW.minus(Duration.ofDays(2)));
        saveAt(bob, charity, 5, NOW.minus(Duration.ofDays(3)));
        saveAt(bob, otherCharity, 7, NOW.minus(Duration.ofDays(1)));
        saveAt(alice, charity, 1000, NOW.minus(Duration.ofDays(10))); // last week, not counted

        List<CharityWindowTotals> totals = transactionRepository.totalsBetween(WEEK_AGO, NOW);

        CharityWindowTotals bees = find(totals, charity).orElseThrow();
        assertThat(bees.name()).isEqualTo("Market Test Bees");
        assertThat(bees.amountPence()).isEqualTo(35L);
        assertThat(bees.donors()).isEqualTo(2L);
        assertThat(bees.donations()).isEqualTo(3L);

        CharityWindowTotals ocean = find(totals, otherCharity).orElseThrow();
        assertThat(ocean.amountPence()).isEqualTo(7L);
        assertThat(ocean.donors()).isEqualTo(1L);
        assertThat(ocean.donations()).isEqualTo(1L);
    }

    @Test
    void charityWithNoDonationsInWindowIsNotReturned() {
        saveAt(alice, charity, 10, NOW.minus(Duration.ofDays(20)));

        assertThat(find(transactionRepository.totalsBetween(WEEK_AGO, NOW), charity)).isEmpty();
    }

    @Test
    void transactionExactlyAtWindowEndIsIncluded() {
        saveAt(alice, charity, 10, NOW);

        assertThat(find(transactionRepository.totalsBetween(WEEK_AGO, NOW), charity)).isPresent();
    }

    @Test
    void transactionExactlyAtWindowStartIsExcluded() {
        saveAt(alice, charity, 10, WEEK_AGO);

        assertThat(find(transactionRepository.totalsBetween(WEEK_AGO, NOW), charity)).isEmpty();
    }

    @Test
    void donationSevenDaysMinusOneMinuteAgoCountsAsThisWeek() {
        saveAt(alice, charity, 10, NOW.minus(Duration.ofDays(7)).plus(Duration.ofMinutes(1)));

        assertThat(find(transactionRepository.totalsBetween(WEEK_AGO, NOW), charity)).isPresent();
        assertThat(find(transactionRepository.totalsBetween(TWO_WEEKS_AGO, WEEK_AGO), charity)).isEmpty();
    }

    @Test
    void donationExactlySevenDaysAgoCountsAsLastWeek() {
        saveAt(alice, charity, 10, NOW.minus(Duration.ofDays(7)));

        assertThat(find(transactionRepository.totalsBetween(WEEK_AGO, NOW), charity)).isEmpty();
        assertThat(find(transactionRepository.totalsBetween(TWO_WEEKS_AGO, WEEK_AGO), charity)).isPresent();
    }

    private Optional<CharityWindowTotals> find(List<CharityWindowTotals> totals, Charity target) {
        return totals.stream().filter(t -> t.charityId().equals(target.getId())).findFirst();
    }

    private void saveAt(User user, Charity charity, int amount, Instant createdAt) {
        Transaction transaction = new Transaction(user, charity, amount);
        transaction.setCreatedAt(createdAt);
        transactionRepository.save(transaction);
    }

    // Same approach as TransactionRepositoryTest: rows inserted without ids so Postgres numbers them.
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
