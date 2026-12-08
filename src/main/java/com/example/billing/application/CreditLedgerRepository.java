package com.example.billing.application;

import com.example.billing.domain.CreditLedgerEntry;
import java.util.List;
import java.util.Optional;

public interface CreditLedgerRepository {

    Optional<CreditLedgerEntry> findByGrantIdempotencyKey(String accountId, String idempotencyKey);

    void insert(CreditLedgerEntry entry);

    List<CreditLedgerEntry> findByAccount(String accountId);
}
