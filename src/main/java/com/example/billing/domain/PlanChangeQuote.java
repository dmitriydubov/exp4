package com.example.billing.domain;

public record PlanChangeQuote(
        String subscriptionId,
        String fromPlanCode,
        String toPlanCode,
        int fromSeats,
        int toSeats,
        ProrationWindow window,
        ProrationAmounts amounts
) {
}
