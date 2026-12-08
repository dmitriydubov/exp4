package com.example.billing.adapter.web;

import com.example.billing.adapter.web.CreditApiViews.CreditLedgerView;
import com.example.billing.application.CreditGrantResult;
import com.example.billing.domain.CreditLedgerEntry;
import java.util.List;
import org.springframework.http.ResponseEntity;

/**
 * Maps organization credit grant outcomes and history ledger entries to HTTP responses and views.
 */
public final class CreditViewMapper {

    private CreditViewMapper() {
    }

    public static ResponseEntity<CreditLedgerView> toGrantResponse(CreditGrantResult result) {
        return IdempotentResponse.of(result.replayed(), buildView(result.entry(), result.replayed()));
    }

    public static List<CreditLedgerView> toHistoryList(List<CreditLedgerEntry> entries) {
        return IdempotentResponse.mapList(entries, entry -> buildView(entry, false));
    }

    private static CreditLedgerView buildView(CreditLedgerEntry entry, boolean replayed) {
        String amount = entry.amount().toString();
        String balanceAfter = entry.balanceAfter().toString();
        return new CreditLedgerView(
                entry.id(),
                entry.accountId(),
                entry.type().name(),
                amount,
                balanceAfter,
                entry.referenceId(),
                entry.reason(),
                entry.createdAt().toString(),
                replayed
        );
    }
}
