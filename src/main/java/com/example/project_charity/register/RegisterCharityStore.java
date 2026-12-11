package com.example.project_charity.register;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The registered charities in the charities table. Imports upsert by charity_number, so a charity keeps its
 * id, auth0_id and points (money raised, in pence); charities that leave the register are kept, as they may have donations.
 */
@Repository
public class RegisterCharityStore {

    static final int BATCH_SIZE = 1_000;

    private static final String INSERT =
            "INSERT INTO charities (charity_number, name, latest_income, points) VALUES (?, ?, ?, 0) "
                    + "ON CONFLICT (charity_number) DO UPDATE SET name = EXCLUDED.name, latest_income = EXCLUDED.latest_income";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public RegisterCharityStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public boolean isEmpty() {
        return !Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM charities WHERE charity_number IS NOT NULL)", Boolean.class));
    }

    public List<RegisterCharity> findAll() {
        return jdbc.query("SELECT charity_number, name, latest_income FROM charities WHERE charity_number IS NOT NULL",
                (rs, i) -> new RegisterCharity(rs.getLong(1), rs.getString(2), (Long) rs.getObject(3, Long.class)));
    }

    /**
     * Adds new charities and updates the name and latest income of known ones, in one transaction.
     * Returns the number of rows written.
     */
    public int upsertAll(Iterator<RegisterCharity> rows) {
        Integer written = transaction.execute(status -> {
            int count = 0;
            List<Object[]> batch = new ArrayList<>(BATCH_SIZE);
            while (rows.hasNext()) {
                RegisterCharity c = rows.next();
                batch.add(new Object[]{c.registeredNumber(), c.name(), c.latestIncome()});
                if (batch.size() == BATCH_SIZE) {
                    count += write(batch);
                }
            }
            return count + write(batch);
        });
        return written == null ? 0 : written;
    }

    private int write(List<Object[]> batch) {
        if (batch.isEmpty()) {
            return 0;
        }
        jdbc.batchUpdate(INSERT, batch);
        int size = batch.size();
        batch.clear();
        return size;
    }
}
