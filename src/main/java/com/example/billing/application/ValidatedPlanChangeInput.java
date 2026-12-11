package com.example.billing.application;

import java.time.Instant;
import java.util.Optional;

record ValidatedPlanChangeInput(
        String subscriptionId,
        String idempotencyKey,
        String targetPlanCode,
        int targetSeats,
        Optional<Instant> effectiveAt
) {
}
