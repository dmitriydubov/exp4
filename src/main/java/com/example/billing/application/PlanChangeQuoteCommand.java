package com.example.billing.application;

public record PlanChangeQuoteCommand(
        String subscriptionId,
        String targetPlanCode,
        Integer targetSeats,
        String effectiveAt
) {
}
