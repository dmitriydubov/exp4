package com.example.billing.adapter.web;

/**
 * HTTP request and response payload records for organization credit operations.
 */
public final class CreditApiViews {

    private CreditApiViews() {
    }

    public record GrantCreditRequest(String idempotencyKey, String amount, String reason) {
    }

    public record CreditLedgerView(
            String id,
            String accountId,
            String type,
            String amount,
            String balanceAfter,
            String referenceId,
            String reason,
            String createdAt,
            boolean replayed
    ) {
    }
}
