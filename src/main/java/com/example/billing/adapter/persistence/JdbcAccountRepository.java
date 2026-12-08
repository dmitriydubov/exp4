package com.example.billing.adapter.persistence;

import com.example.billing.application.AccountRepository;
import com.example.billing.domain.Account;
import com.example.billing.domain.AccountStatus;
import com.example.billing.domain.Money;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Relational persistence adapter for customer accounts and their credit balances.
 */
public class JdbcAccountRepository implements AccountRepository {

    private static final String COLUMNS = "id, external_ref, name, status, credit_balance, created_at";

    private final JdbcClient jdbc;

    public JdbcAccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Account> findById(String id) {
        return findOne(id, "");
    }

    @Override
    public Optional<Account> findByIdForUpdate(String id) {
        return findOne(id, " FOR UPDATE");
    }

    @Override
    public boolean insertIfAbsent(Account account) {
        return JdbcRepositorySupport.tryInsertRow(
                jdbc, "accounts", COLUMNS,
                account.id(), account.externalRef(), account.name(),
                account.status().name(), account.creditBalance().asBigDecimal(),
                JdbcRepositorySupport.toUtc(account.createdAt())
        );
    }

    @Override
    public void updateStatus(String id, AccountStatus status) {
        JdbcRepositorySupport.execute(jdbc, "UPDATE accounts SET status = :status WHERE id = :id",
                JdbcRepositorySupport.params("status", status.name(), "id", id));
    }

    @Override
    public void updateCreditBalance(String id, Money creditBalance) {
        JdbcRepositorySupport.execute(jdbc, "UPDATE accounts SET credit_balance = :balance WHERE id = :id",
                JdbcRepositorySupport.params("balance", creditBalance.asBigDecimal(), "id", id));
    }

    private Optional<Account> findOne(String id, String lockClause) {
        String sql = "SELECT " + COLUMNS + " FROM accounts WHERE id = :id" + lockClause;
        return JdbcRepositorySupport.queryOptional(jdbc, sql, Map.of("id", id), JdbcAccountRepository::mapAccount);
    }

    private static Account mapAccount(ResultSet rs) throws SQLException {
        JdbcRowReader row = new JdbcRowReader(rs);
        return new Account(
                row.text("id"),
                row.text("external_ref"),
                row.text("name"),
                row.enumValue("status", AccountStatus.class),
                row.money("credit_balance"),
                row.instant("created_at")
        );
    }
}
