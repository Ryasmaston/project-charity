package com.example.project_charity.register;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** The register_charities table. */
@Repository
public class RegisterCharityStore {

    static final int BATCH_SIZE = 1_000;

    private static final String INSERT =
            "INSERT INTO register_charities (registered_number, name, latest_income) VALUES (?, ?, ?) "
                    + "ON CONFLICT (registered_number) DO NOTHING";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public RegisterCharityStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public boolean isEmpty() {
        return !Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM register_charities)", Boolean.class));
    }

    public List<RegisterCharity> findAll() {
        return jdbc.query("SELECT registered_number, name, latest_income FROM register_charities",
                (rs, i) -> new RegisterCharity(rs.getLong(1), rs.getString(2), (Long) rs.getObject(3, Long.class)));
    }

    /**
     * Swaps the whole table for the given rows in one transaction. TRUNCATE (unlike DELETE) frees the
     * old rows' space straight away, so daily refreshes don't bloat the database.
     * Returns the number of rows written.
     */
    public int replaceAll(Iterator<RegisterCharity> rows) {
        Integer written = transaction.execute(status -> {
            jdbc.execute("TRUNCATE register_charities");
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
