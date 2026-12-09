package com.example.project_charity.seed;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.TransactionRepository;
import com.example.project_charity.repository.UserRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Dev-only: on every startup, finds or creates the fictional seed charities and users (never
 * deleting them, so their ids stay the same and pie slices, which cascade from charities,
 * survive), replaces the seed users' donations with fresh ones dated relative to now, and sets
 * each seed charity's points to the sum of all its donations. Never runs under the test profile.
 */
@Component
@Profile("dev")
public class DevDataSeeder implements ApplicationRunner {

    public static final String SEED_USER_PREFIX = "seed_user_";
    public static final int SEED_USER_COUNT = 10;

    public static final String GIANT_1 = "Bright Paws Rescue (Demo)";
    public static final String GIANT_2 = "Clearwater Wells Fund (Demo)";
    public static final String RISER = "Lantern Youth Club (Demo)";
    public static final String FALLER = "Riverbank Food Share (Demo)";
    public static final String QUIET_1 = "Little Acorn Library (Demo)";
    public static final String QUIET_2 = "Hilltop Hedgehog Haven (Demo)";
    public static final String DORMANT = "Old Mill Heritage Trust (Demo)";
    public static final String NEWCOMER = "Starling Night Shelter (Demo)";

    public static final List<String> SEED_CHARITY_NAMES =
            List.of(GIANT_1, GIANT_2, RISER, FALLER, QUIET_1, QUIET_2, DORMANT, NEWCOMER);

    private static final long RANDOM_SEED = 42L;
    private static final int SEED_USER_POINTS = 1000;
    private static final int DAYS_OF_HISTORY = 60;
    private static final int SECONDS_PER_DAY = 24 * 60 * 60;

    private final JdbcTemplate jdbcTemplate;
    private final UserRepository userRepository;
    private final CharityRepository charityRepository;
    private final TransactionRepository transactionRepository;

    public DevDataSeeder(JdbcTemplate jdbcTemplate,
                         UserRepository userRepository,
                         CharityRepository charityRepository,
                         TransactionRepository transactionRepository) {
        this.jdbcTemplate = jdbcTemplate;
        this.userRepository = userRepository;
        this.charityRepository = charityRepository;
        this.transactionRepository = transactionRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seed(Instant.now());
    }

    @Transactional
    public void seed(Instant now) {
        deleteSeedUserTransactions();

        Random random = new Random(RANDOM_SEED);
        List<User> users = findOrCreateUsers();
        Map<String, Charity> charities = findOrCreateCharities();

        List<Transaction> transactions = new ArrayList<>();
        Donor donor = (charityName, daysAgo, amount) -> {
            Instant createdAt = now
                    .minus(Duration.ofDays(daysAgo))
                    .minusSeconds(random.nextInt(SECONDS_PER_DAY));
            Transaction transaction = new Transaction(
                    users.get(random.nextInt(users.size())), charities.get(charityName), amount);
            transaction.setCreatedAt(createdAt);
            transactions.add(transaction);
        };

        steadyGiant(GIANT_1, donor, random);
        steadyGiant(GIANT_2, donor, random);
        riser(donor, random);
        faller(donor, random);
        quiet(QUIET_1, donor, random);
        quiet(QUIET_2, donor, random);
        dormant(donor, random);
        newcomer(donor, random);

        transactionRepository.saveAll(transactions);
        charityRepository.flush();
        setPointsFromAllTransactions(charities.values());
    }

    /** Only the seed users' own donations are replaced; real users' donations are kept. */
    private void deleteSeedUserTransactions() {
        jdbcTemplate.update(
                "DELETE FROM transactions WHERE user_id IN (SELECT id FROM users WHERE username LIKE '" +
                SEED_USER_PREFIX.replace("_", "\\_") + "%')");
    }

    private List<User> findOrCreateUsers() {
        List<User> users = new ArrayList<>();
        for (int i = 1; i <= SEED_USER_COUNT; i++) {
            String username = SEED_USER_PREFIX + i;
            User user = userRepository.findByUsername(username)
                    .orElseGet(() -> new User(null, username, username + "@example.com", SEED_USER_POINTS));
            user.setPoints(SEED_USER_POINTS);
            users.add(user);
        }
        return userRepository.saveAll(users);
    }

    private Map<String, Charity> findOrCreateCharities() {
        Map<String, Charity> charities = new LinkedHashMap<>();
        for (String name : SEED_CHARITY_NAMES) {
            Charity charity = charityRepository.findByName(name)
                    .orElseGet(() -> charityRepository.save(new Charity(null, name, 0)));
            charities.put(name, charity);
        }
        return charities;
    }

    /** Points are the sum of every donation to the charity, including real users' ones. */
    private void setPointsFromAllTransactions(Collection<Charity> charities) {
        Long[] ids = charities.stream().map(Charity::getId).toArray(Long[]::new);
        Map<Long, Integer> totals = new HashMap<>();
        jdbcTemplate.query(
                "SELECT charity_id, SUM(points_amount) FROM transactions WHERE charity_id = ANY(?) GROUP BY charity_id",
                rs -> { totals.put(rs.getLong(1), rs.getInt(2)); },
                (Object) ids);
        charities.forEach(charity -> charity.setPoints(totals.getOrDefault(charity.getId(), 0)));
        charityRepository.flush();
    }

    /** Most days, several large donations. */
    private void steadyGiant(String name, Donor donor, Random random) {
        for (int day = 0; day < DAYS_OF_HISTORY; day++) {
            if (random.nextInt(100) < 85) {
                donateMany(name, day, between(random, 4, 8), 50, 200, donor, random);
            }
        }
    }

    /**
     * Modest activity every day of the previous week (so it has points last week, which the
     * Rising view requires), then points roughly triple in the last 7 days.
     */
    private void riser(Donor donor, Random random) {
        for (int day = 7; day < 14; day++) {
            donateMany(RISER, day, between(random, 2, 4), 50, 100, donor, random);
        }
        for (int day = 0; day < 7; day++) {
            donateMany(RISER, day, between(random, 6, 10), 50, 150, donor, random);
        }
    }

    /** Busy the previous week, then points drop by about two thirds in the last 7 days. */
    private void faller(Donor donor, Random random) {
        for (int day = 7; day < 14; day++) {
            donateMany(FALLER, day, between(random, 6, 10), 50, 150, donor, random);
        }
        for (int day = 0; day < 7; day++) {
            donateMany(FALLER, day, between(random, 2, 4), 50, 150, donor, random);
        }
    }

    /** A few small donations spread across the whole history. */
    private void quiet(String name, Donor donor, Random random) {
        int count = between(random, 8, 12);
        for (int i = 0; i < count; i++) {
            donor.donate(name, random.nextInt(DAYS_OF_HISTORY), between(random, 5, 25));
        }
    }

    /** Donations only older than 14 days. */
    private void dormant(Donor donor, Random random) {
        for (int day = 15; day < DAYS_OF_HISTORY; day++) {
            if (random.nextInt(100) < 60) {
                donateMany(DORMANT, day, between(random, 1, 4), 20, 100, donor, random);
            }
        }
    }

    /** Donations only in the last 3 days. */
    private void newcomer(Donor donor, Random random) {
        for (int day = 0; day < 3; day++) {
            donateMany(NEWCOMER, day, between(random, 3, 6), 20, 120, donor, random);
        }
    }

    private void donateMany(String name, int daysAgo, int count, int minAmount, int maxAmount,
                            Donor donor, Random random) {
        for (int i = 0; i < count; i++) {
            donor.donate(name, daysAgo, between(random, minAmount, maxAmount));
        }
    }

    private static int between(Random random, int min, int max) {
        return min + random.nextInt(max - min + 1);
    }

    @FunctionalInterface
    private interface Donor {
        void donate(String charityName, int daysAgo, int amount);
    }
}
