package com.example.project_charity.repository;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieSlice;
import com.example.project_charity.model.PieVisibility;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Limit;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Guards against N+1 queries: each list, and what its pages read from it, takes a fixed number of SQL statements
// however many rows it has. Runs against the real project-charity-test Postgres database; each test is rolled back.
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class QueryCountTest {

    private static final int ROWS = 5;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private PieRepository pieRepository;

    @Autowired
    private TestEntityManager entityManager;

    private Statistics statistics;
    private final List<User> users = new ArrayList<>();
    private final List<Charity> charities = new ArrayList<>();

    @BeforeEach
    void setUp() {
        statistics = entityManager.getEntityManager().getEntityManagerFactory()
                .unwrap(SessionFactory.class).getStatistics();
        for (int i = 0; i < ROWS; i++) {
            users.add(insertUser("querycount" + i));
            charities.add(insertCharity("Query Count Charity " + i));
            charities.add(insertCharity("Query Count Charity " + i + "b"));
        }
    }

    // Profile page, Your giving and /api/users/me/donations: each donation's charity
    @Test
    void aUsersDonationsLoadTheirCharitiesInOneQuery() {
        User giver = users.getFirst();
        charities.forEach(charity -> transactionRepository.save(new Transaction(giver, charity, 100)));
        startCounting();

        long statements = countWhile(() -> transactionRepository.findByUserIdOrderByCreatedAtDesc(giver.getId())
                .forEach(t -> t.getCharity().getName()));

        assertThat(statements).isLessThanOrEqualTo(2);   // the donations with their charities, and the giver
    }

    // The charity dashboard: each donation's donor
    @Test
    void aCharitysDonationsLoadTheirDonorsInOneQuery() {
        Charity charity = charities.getFirst();
        users.forEach(user -> transactionRepository.save(new Transaction(user, charity, 100)));
        startCounting();

        long statements = countWhile(() -> transactionRepository.findByCharityIdOrderByCreatedAtDesc(charity.getId())
                .forEach(t -> t.getUser().getUsername()));

        assertThat(statements).isLessThanOrEqualTo(2);   // the donations with their donors, and the charity
    }

    // The /pies page and /api/pies/public: each pie's owner, slices and the slices' charities
    @Test
    void publicPiesLoadOwnersSlicesAndCharitiesInBatches() {
        Instant shared = Instant.now().plus(1, ChronoUnit.DAYS);   // newer than any pie already in the database
        for (int i = 0; i < ROWS; i++) {
            savePie(users.get(i), "Query count pie " + i, PieVisibility.PUBLIC, shared.plusSeconds(i),
                    charities.get(2 * i), charities.get(2 * i + 1));
        }
        startCounting();

        long statements = countWhile(() -> pieRepository.findPublicNewest(Limit.of(ROWS))
                .forEach(QueryCountTest::readEverything));

        // The pies, their owners, their slices with charities: 3. Without batch fetching it was 1 + 5 owners + 5 slice lists = 11
        assertThat(statements).isLessThanOrEqualTo(3);
    }

    // /api/pies and the schedule form: a user's pies, their slices and the slices' charities
    @Test
    void aUsersPiesLoadSlicesAndCharitiesInBatches() {
        User owner = users.getFirst();
        for (int i = 0; i < ROWS; i++) {
            savePie(owner, "Query count pie " + i, PieVisibility.PRIVATE, null,
                    charities.get(2 * i), charities.get(2 * i + 1));
        }
        startCounting();

        long statements = countWhile(() -> pieRepository.findByUserIdOrderByCreatedAtAsc(owner.getId())
                .forEach(QueryCountTest::readEverything));

        // The pies, the owner, their slices with charities: 3. Without batch fetching it was 1 + 1 owner + 5 slice lists = 7
        assertThat(statements).isLessThanOrEqualTo(3);
    }

    private static void readEverything(Pie pie) {
        if (pie.getUser() != null) {
            pie.getUser().getUsername();
        }
        pie.getSlices().forEach(slice -> slice.getCharity().getName());
    }

    // Writes everything and empties the persistence context, so the query under test loads from the database
    private void startCounting() {
        entityManager.flush();
        entityManager.clear();
    }

    private long countWhile(Runnable work) {
        statistics.clear();
        work.run();
        return statistics.getPrepareStatementCount();
    }

    private void savePie(User owner, String name, PieVisibility visibility, Instant sharedAt, Charity first, Charity second) {
        Pie pie = new Pie();
        pie.setUser(owner);
        pie.setName(name);
        pie.setVisibility(visibility);
        pie.setSharedAt(sharedAt);
        pie.getSlices().add(new PieSlice(pie, first, 60));
        pie.getSlices().add(new PieSlice(pie, second, 40));
        pieRepository.save(pie);
    }

    // Same as TransactionRepositoryTest: the NOT NULL columns aren't all mapped, so rows are inserted with SQL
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
