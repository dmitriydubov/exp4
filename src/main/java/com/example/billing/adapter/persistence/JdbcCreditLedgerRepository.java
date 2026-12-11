package com.example.billing.adapter.persistence;

import com.example.billing.adapter.persistence.OwnedLedgerJdbcSupport.OwnerTable;
import com.example.billing.application.CreditLedgerRepository;
import com.example.billing.domain.CreditEntryType;
import com.example.billing.domain.CreditLedgerEntry;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Relational persistence adapter for ordered organization credit ledger entries.
 */
public class JdbcCreditLedgerRepository implements CreditLedgerRepository {

    private static final OwnerTable TABLE = new OwnerTable(
            "id, account_id, idempotency_key, entry_type, amount, balance_after, reference_id, reason, created_at"
            + " FROM credit_ledger",
            "account_id"
    );

    private final OwnedLedgerJdbcSupport<CreditLedgerEntry> support;

    public JdbcCreditLedgerRepository(JdbcClient jdbc) {
        this.support = new OwnedLedgerJdbcSupport<>(jdbc, "credit_ledger", TABLE, JdbcCreditLedgerRepository::mapEntry);
    }

    @Override
    public Optional<CreditLedgerEntry> findByGrantIdempotencyKey(String accountId, String idempotencyKey) {
        return support.findByOwnerAndKey(accountId, idempotencyKey);
    }

    @Override
    public void insert(CreditLedgerEntry entry) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", entry.id());
        row.put("account_id", entry.accountId());
        row.put("idempotency_key", entry.idempotencyKey());
        row.put("entry_type", entry.type().name());
        row.put("amount", entry.amount().asBigDecimal());
        row.put("balance_after", entry.balanceAfter().asBigDecimal());
        row.put("reference_id", entry.referenceId());
        row.put("reason", entry.reason());
        row.put("created_at", JdbcRepositorySupport.toUtc(entry.createdAt()));
        support.insertNamed(row);
    }

    @Override
    public List<CreditLedgerEntry> findByAccount(String accountId) {
        return support.listByOwner(accountId);
    }

    private static CreditLedgerEntry mapEntry(JdbcRowReader row) throws SQLException {
        return new CreditLedgerEntry(
                row.text("id"), row.text("account_id"), row.text("idempotency_key"),
                row.enumValue("entry_type", CreditEntryType.class),
                row.money("amount"), row.money("balance_after"),
                row.text("reference_id"), row.text("reason"), row.instant("created_at")
        );
    }
}
