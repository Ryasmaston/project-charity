package com.example.project_charity.seed;

import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieVisibility;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.PieCopyCount;
import com.example.project_charity.repository.PieRepository;
import com.example.project_charity.repository.TransactionRepository;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.example.project_charity.seed.DevDataSeeder.*;
import static org.assertj.core.api.Assertions.assertThat;

// Runs against the real project-charity-test Postgres database; each test is rolled back.
// The seeder is @Profile("dev"), so it is built by hand here rather than injected.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class DevDataSeederTest {

    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    private static final String SEED_CHARITY_IDS =
            "SELECT id FROM charities WHERE name = ANY(?)";

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private CharityRepository charityRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private PieRepository pieRepository;
    @Autowired private TestEntityManager entityManager;

    private DevDataSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new DevDataSeeder(jdbcTemplate, userRepository, charityRepository, transactionRepository, pieRepository);
    }

    // --- creates the data ---

    @Test
    void seedCreatesEightCharitiesTenUsersAndTransactions() {
        seeder.seed(NOW);

        assertThat(countSeedCharities()).isEqualTo(8);
        assertThat(countSeedUsers()).isEqualTo(10);
        assertThat(countSeedTransactions()).isGreaterThan(0);
    }

    @Test
    void seedCharityNamesAreFictionalAndFitTheColumn() {
        assertThat(SEED_CHARITY_NAMES).hasSize(8).doesNotHaveDuplicates()
                .allSatisfy(name -> {
                    assertThat(name).endsWith("(Demo)");
                    assertThat(name.length()).isLessThanOrEqualTo(50);
                });
    }

    @Test
    void seedUsersHaveExpectedUsernameEmailBalanceAndNoAuth0Id() {
        seeder.seed(NOW);

        for (int i = 1; i <= 10; i++) {
            Map<String, Object> user = jdbcTemplate.queryForMap(
                    "SELECT email, points, auth0_id FROM users WHERE username = ?", "seed_user_" + i);
            assertThat(user.get("email")).isEqualTo("seed_user_" + i + "@example.com");
            assertThat(user.get("points")).isEqualTo(1000);
            assertThat(user.get("auth0_id")).isNull();
        }
    }

    @Test
    void charityRaisedPenceEqualsSumOfTheirTransactions() {
        seeder.seed(NOW);

        for (String name : SEED_CHARITY_NAMES) {
            Integer raisedPence = jdbcTemplate.queryForObject(
                    "SELECT points FROM charities WHERE name = ?", Integer.class, name);
            int total = donations(name).stream().mapToInt(Donation::amount).sum();
            assertThat(raisedPence).as(name).isEqualTo(total).isPositive();
        }
    }

    @Test
    void seedTransactionsAreAllFromSeedUsers() {
        seeder.seed(NOW);

        Integer fromOthers = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM transactions t JOIN users u ON u.id = t.user_id " +
                "WHERE t.charity_id IN (" + SEED_CHARITY_IDS + ") AND u.username NOT LIKE 'seed\\_user\\_%'",
                Integer.class, (Object) SEED_CHARITY_NAMES.toArray(new String[0]));
        assertThat(fromOthers).isZero();
    }

    // --- patterns for the market views ---

    @Test
    void allTransactionsAreWithinLast60Days() {
        seeder.seed(NOW);

        for (String name : SEED_CHARITY_NAMES) {
            assertThat(donations(name)).as(name).allSatisfy(d -> {
                assertThat(d.createdAt()).isBeforeOrEqualTo(NOW);
                assertThat(d.createdAt()).isAfter(daysAgo(60));
            });
        }
    }

    @Test
    void steadyGiantsHaveManyDonationsOnMostDays() {
        seeder.seed(NOW);

        for (String giant : List.of(GIANT_1, GIANT_2)) {
            List<Donation> donations = donations(giant);
            long activeDays = donations.stream()
                    .map(d -> Duration.between(d.createdAt(), NOW).toDays()).distinct().count();
            assertThat(activeDays).as(giant).isGreaterThanOrEqualTo(45);
            assertThat(donations.size()).as(giant).isGreaterThan(200);
        }
    }

    @Test
    void riserHasDonationsInPrevious7DaysAndAtLeast3DonationsInLast7Days() {
        seeder.seed(NOW);

        assertThat(penceBetween(RISER, 14, 7)).isPositive();
        assertThat(countBetween(RISER, 7, 0)).isGreaterThanOrEqualTo(3);
    }

    @Test
    void riserHasDonationsOnEveryDayOfThePreviousWeek() {
        seeder.seed(NOW);

        for (int day = 7; day < 14; day++) {
            assertThat(countBetween(RISER, day + 1, day)).as("day " + day).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void riserHasMoreDonationsInLast7DaysThanPrevious7() {
        seeder.seed(NOW);

        assertThat(countBetween(RISER, 7, 0)).isGreaterThan(countBetween(RISER, 14, 7));
    }

    @Test
    void riserHasHighestGrowthOfAllSeedCharities() {
        seeder.seed(NOW);

        double riserGrowth = growth(RISER);
        for (String name : SEED_CHARITY_NAMES) {
            if (name.equals(RISER) || penceBetween(name, 14, 7) == 0) {
                continue;
            }
            assertThat(growth(name)).as(name).isLessThan(riserGrowth);
        }
    }

    @Test
    void fallerHasFewerDonationsInLast7DaysThanPrevious7() {
        seeder.seed(NOW);

        assertThat(countBetween(FALLER, 7, 0)).isLessThan(countBetween(FALLER, 14, 7));
        assertThat(penceBetween(FALLER, 7, 0)).isLessThan(penceBetween(FALLER, 14, 7));
    }

    @Test
    void quietCharitiesHaveAFewSmallDonations() {
        seeder.seed(NOW);

        for (String quiet : List.of(QUIET_1, QUIET_2)) {
            List<Donation> donations = donations(quiet);
            assertThat(donations.size()).as(quiet).isBetween(3, 15);
            assertThat(donations).allSatisfy(d -> assertThat(d.amount()).isLessThanOrEqualTo(25));
        }
    }

    @Test
    void dormantHasNoDonationsInLast14Days() {
        seeder.seed(NOW);

        assertThat(donations(DORMANT)).isNotEmpty()
                .allSatisfy(d -> assertThat(d.createdAt()).isBefore(daysAgo(14)));
    }

    @Test
    void newcomerOnlyHasDonationsInLast3Days() {
        seeder.seed(NOW);

        assertThat(donations(NEWCOMER)).isNotEmpty()
                .allSatisfy(d -> assertThat(d.createdAt()).isAfter(daysAgo(3)));
    }

    // --- re-running ---

    @Test
    void seedingTwiceKeepsCountsTheSame() {
        seeder.seed(NOW);
        int charities = countSeedCharities();
        int users = countSeedUsers();
        int transactions = countSeedTransactions();

        seeder.seed(NOW);

        assertThat(countSeedCharities()).isEqualTo(charities);
        assertThat(countSeedUsers()).isEqualTo(users);
        assertThat(countSeedTransactions()).isEqualTo(transactions);
    }

    @Test
    void reseedingLaterMovesDatesForward() {
        seeder.seed(NOW);
        int transactions = countSeedTransactions();
        Instant later = NOW.plus(Duration.ofDays(5));

        seeder.seed(later);

        assertThat(countSeedTransactions()).isEqualTo(transactions);
        Timestamp newest = jdbcTemplate.queryForObject(
                "SELECT max(created_at) FROM transactions WHERE charity_id IN (" + SEED_CHARITY_IDS + ")",
                Timestamp.class, (Object) SEED_CHARITY_NAMES.toArray(new String[0]));
        assertThat(newest.toInstant()).isAfter(NOW).isBeforeOrEqualTo(later);
    }

    @Test
    void seedIsDeterministic() {
        seeder.seed(NOW);
        List<String> first = snapshot();

        seeder.seed(NOW);

        assertThat(snapshot()).isEqualTo(first);
    }

    @Test
    void seedingTwiceKeepsSeedCharityAndUserIds() {
        seeder.seed(NOW);
        Map<String, Long> charityIds = seedCharityIds();
        Map<String, Long> userIds = seedUserIds();

        seeder.seed(NOW.plus(Duration.ofDays(5)));

        assertThat(seedCharityIds()).hasSize(8).isEqualTo(charityIds);
        assertThat(seedUserIds()).hasSize(10).isEqualTo(userIds);
    }

    @Test
    void pieSliceForSeedCharitySurvivesReseeding() {
        seeder.seed(NOW);
        Long aliceId = insertAlice();
        Long pieId = jdbcTemplate.queryForObject(
                "INSERT INTO pies (user_id, name) VALUES (?, 'My pie') RETURNING id", Long.class, aliceId);
        Long giantId = seedCharityIds().get(GIANT_1);
        Long sliceId = jdbcTemplate.queryForObject(
                "INSERT INTO pie_slices (pie_id, charity_id, percentage) VALUES (?, ?, 100) RETURNING id",
                Long.class, pieId, giantId);
        clearPersistenceContext();

        seeder.seed(NOW);

        assertThat(count("SELECT count(*) FROM pie_slices WHERE id = ? AND charity_id = ?", sliceId, giantId))
                .isEqualTo(1);
    }

    @Test
    void realUserDonationToSeedCharitySurvivesReseedingAndCountsInRaisedPence() {
        seeder.seed(NOW);
        int seededPence = charityRaisedPence(QUIET_1);
        Long aliceId = insertAlice();
        Long donationId = jdbcTemplate.queryForObject(
                "INSERT INTO transactions (user_id, charity_id, points_amount, created_at) " +
                "VALUES (?, ?, 500, ?) RETURNING id",
                Long.class, aliceId, seedCharityIds().get(QUIET_1), Timestamp.from(daysAgo(1)));
        clearPersistenceContext();

        seeder.seed(NOW);

        assertThat(count("SELECT count(*) FROM transactions WHERE id = ?", donationId)).isEqualTo(1);
        int total = donations(QUIET_1).stream().mapToInt(Donation::amount).sum();
        assertThat(charityRaisedPence(QUIET_1)).isEqualTo(seededPence + 500).isEqualTo(total);
    }

    @Test
    void reseedingResetsSeedUserBalanceTo1000() {
        seeder.seed(NOW);
        jdbcTemplate.update("UPDATE users SET points = 5 WHERE username = 'seed_user_1'");
        clearPersistenceContext();

        seeder.seed(NOW);

        assertThat(count("SELECT points FROM users WHERE username = 'seed_user_1'")).isEqualTo(1000);
    }

    @Test
    void seedDoesNotDeleteOtherCharitiesUsersOrTheirTransactions() {
        Long aliceId = jdbcTemplate.queryForObject(
                "INSERT INTO users (username, email, points) VALUES ('alice', 'alice@example.com', 100) RETURNING id",
                Long.class);
        Long realCharityId = jdbcTemplate.queryForObject(
                "INSERT INTO charities (name, points) VALUES ('Real Charity', 30) RETURNING id", Long.class);
        jdbcTemplate.update(
                "INSERT INTO transactions (user_id, charity_id, points_amount, created_at) VALUES (?, ?, 30, now())",
                aliceId, realCharityId);

        seeder.seed(NOW);
        seeder.seed(NOW);

        assertThat(count("SELECT count(*) FROM users WHERE id = ?", aliceId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM charities WHERE id = ?", realCharityId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM transactions WHERE user_id = ? AND charity_id = ?",
                aliceId, realCharityId)).isEqualTo(1);
    }

    // --- pies ---

    @Test
    void seedPiesFollowThePieRules() {
        Set<String> ownerAndName = new HashSet<>();
        for (int i = 0; i < SEED_PIES.size(); i++) {
            SeedPie pie = SEED_PIES.get(i);
            assertThat(pie.slices().values().stream().mapToInt(Integer::intValue).sum()).as(pie.name()).isEqualTo(100);
            assertThat(pie.slices()).as(pie.name()).hasSizeBetween(1, 8);
            assertThat(SEED_CHARITY_NAMES).containsAll(pie.slices().keySet());
            assertThat(pie.name().length()).isLessThanOrEqualTo(50);
            assertThat(pie.owner()).isBetween(1, SEED_USER_COUNT);
            assertThat(ownerAndName.add(pie.owner() + "|" + pie.name())).as("unique per owner: " + pie.name()).isTrue();
            if (pie.copyOf() != null) {
                // originals must be created first, and copied pies must be public
                assertThat(SEED_PIES.subList(0, i)).contains(pie.copyOf());
                assertThat(pie.copyOf().visibility()).isEqualTo(PieVisibility.PUBLIC);
                assertThat(pie.copyOf().owner()).isNotEqualTo(pie.owner());
            }
        }
    }

    @Test
    void seedCreatesSeedUsersPiesWithSlicesAndCopies() {
        seeder.seed(NOW);
        clearPersistenceContext();

        assertThat(countSeedPies()).isEqualTo(SEED_PIES.size());
        assertThat(count("SELECT count(*) FROM pie_slices s JOIN pies p ON p.id = s.pie_id " +
                "JOIN users u ON u.id = p.user_id WHERE u.username LIKE 'seed\\_user\\_%'"))
                .isEqualTo(SEED_PIES.stream().mapToInt(p -> p.slices().size()).sum());

        Map<String, Long> copies = copiesOfPublicSeedPies();
        assertThat(copies).containsEntry("Animal lovers", 3L).containsEntry("Water and food", 2L)
                .containsEntry("Local heroes", 1L).containsEntry("Local heroes, my mix", 1L)
                .containsEntry("Heritage", 0L);
    }

    @Test
    void seedPiesGiveThePopularAndNewTabsDifferentOrders() {
        seeder.seed(NOW);
        clearPersistenceContext();

        assertThat(publicSeedPieNames(pieRepository.findPublicMostCopied(Limit.of(50)))).containsExactly(
                "Animal lovers", "Water and food", "Local heroes, my mix", "Local heroes", "Heritage", "Something for everyone");
        assertThat(publicSeedPieNames(pieRepository.findPublicNewest(Limit.of(50)))).containsExactly(
                "Heritage", "Something for everyone", "Local heroes, my mix", "Local heroes", "Water and food", "Animal lovers");
    }

    @Test
    void reseedingKeepsSeedPiesAndRestoresDeletedOnes() {
        seeder.seed(NOW);
        clearPersistenceContext();
        Map<String, Long> before = seedPieIds();
        jdbcTemplate.update("DELETE FROM pies WHERE name = 'Heritage'");
        clearPersistenceContext();

        seeder.seed(NOW.plus(Duration.ofDays(5)));
        clearPersistenceContext();

        Map<String, Long> after = seedPieIds();
        assertThat(countSeedPies()).isEqualTo(SEED_PIES.size());
        before.remove("seed_user_5|Heritage");
        assertThat(after).containsAllEntriesOf(before);
        assertThat(copiesOfPublicSeedPies()).containsEntry("Animal lovers", 3L);
    }

    // --- helpers ---

    private int countSeedPies() {
        return count("SELECT count(*) FROM pies p JOIN users u ON u.id = p.user_id WHERE u.username LIKE 'seed\\_user\\_%'");
    }

    private Map<String, Long> seedPieIds() {
        Map<String, Long> ids = new HashMap<>();
        jdbcTemplate.query("SELECT u.username || '|' || p.name, p.id FROM pies p JOIN users u ON u.id = p.user_id " +
                        "WHERE u.username LIKE 'seed\\_user\\_%'",
                rs -> { ids.put(rs.getString(1), rs.getLong(2)); });
        return ids;
    }

    // Public seed pie name -> how many pies were copied from it
    private Map<String, Long> copiesOfPublicSeedPies() {
        Map<Long, String> names = new HashMap<>();
        jdbcTemplate.query("SELECT p.id, p.name FROM pies p JOIN users u ON u.id = p.user_id " +
                        "WHERE u.username LIKE 'seed\\_user\\_%' AND p.visibility = 'PUBLIC'",
                rs -> { names.put(rs.getLong(1), rs.getString(2)); });
        Map<Long, Long> counts = pieRepository.countCopies(names.keySet()).stream()
                .collect(Collectors.toMap(PieCopyCount::pieId, PieCopyCount::copies));
        return names.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getValue, e -> counts.getOrDefault(e.getKey(), 0L)));
    }

    private List<String> publicSeedPieNames(List<Pie> pies) {
        return pies.stream()
                .filter(p -> p.getUser().getUsername().startsWith(SEED_USER_PREFIX))
                .map(Pie::getName)
                .toList();
    }


    // The seeder loads entities through JPA, so drop stale copies after changing rows with JDBC.
    private void clearPersistenceContext() {
        entityManager.flush();
        entityManager.clear();
    }

    private Long insertAlice() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (username, email, points) VALUES ('alice', 'alice@example.com', 100) RETURNING id",
                Long.class);
    }

    private int charityRaisedPence(String name) {
        return count("SELECT points FROM charities WHERE name = ?", name);
    }

    private Map<String, Long> seedCharityIds() {
        Map<String, Long> ids = new HashMap<>();
        jdbcTemplate.query("SELECT name, id FROM charities WHERE name = ANY(?)",
                rs -> { ids.put(rs.getString(1), rs.getLong(2)); },
                (Object) SEED_CHARITY_NAMES.toArray(new String[0]));
        return ids;
    }

    private Map<String, Long> seedUserIds() {
        Map<String, Long> ids = new HashMap<>();
        jdbcTemplate.query("SELECT username, id FROM users WHERE username LIKE 'seed\\_user\\_%'",
                rs -> { ids.put(rs.getString(1), rs.getLong(2)); });
        return ids;
    }

    private record Donation(int amount, Instant createdAt) {}

    private List<Donation> donations(String charityName) {
        return jdbcTemplate.query(
                "SELECT t.points_amount, t.created_at FROM transactions t " +
                "JOIN charities c ON c.id = t.charity_id WHERE c.name = ?",
                (rs, i) -> new Donation(rs.getInt(1), rs.getTimestamp(2).toInstant()),
                charityName);
    }

    private List<Donation> between(String charityName, int fromDaysAgo, int toDaysAgo) {
        Instant from = daysAgo(fromDaysAgo);
        Instant to = daysAgo(toDaysAgo);
        return donations(charityName).stream()
                .filter(d -> d.createdAt().isAfter(from) && !d.createdAt().isAfter(to))
                .toList();
    }

    private int countBetween(String charityName, int fromDaysAgo, int toDaysAgo) {
        return between(charityName, fromDaysAgo, toDaysAgo).size();
    }

    private int penceBetween(String charityName, int fromDaysAgo, int toDaysAgo) {
        return between(charityName, fromDaysAgo, toDaysAgo).stream().mapToInt(Donation::amount).sum();
    }

    private double growth(String charityName) {
        return (double) penceBetween(charityName, 7, 0) / penceBetween(charityName, 14, 7);
    }

    private Instant daysAgo(int days) {
        return NOW.minus(Duration.ofDays(days));
    }

    private List<String> snapshot() {
        return jdbcTemplate.queryForList(
                "SELECT c.name || '|' || u.username || '|' || t.points_amount || '|' || t.created_at " +
                "FROM transactions t JOIN charities c ON c.id = t.charity_id JOIN users u ON u.id = t.user_id " +
                "WHERE c.name = ANY(?) ORDER BY t.created_at, c.name, t.points_amount, u.username",
                String.class, (Object) SEED_CHARITY_NAMES.toArray(new String[0]));
    }

    private int countSeedCharities() {
        return count("SELECT count(*) FROM charities WHERE name = ANY(?)",
                (Object) SEED_CHARITY_NAMES.toArray(new String[0]));
    }

    private int countSeedUsers() {
        return count("SELECT count(*) FROM users WHERE username LIKE 'seed\\_user\\_%'");
    }

    private int countSeedTransactions() {
        return count("SELECT count(*) FROM transactions WHERE charity_id IN (" + SEED_CHARITY_IDS + ")",
                (Object) SEED_CHARITY_NAMES.toArray(new String[0]));
    }

    private int count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Integer.class, args);
    }
}
