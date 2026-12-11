package com.example.billing.domain;

import java.time.Instant;

public record PlanChange(
        String id,
        String idempotencyKey,
        PlanChangeQuote quote,
        String prorationInvoiceId,
        Instant appliedAt
) {
}
