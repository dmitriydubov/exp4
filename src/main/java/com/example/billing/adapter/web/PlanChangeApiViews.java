package com.example.billing.adapter.web;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

/**
 * HTTP request and response payload records for mid-cycle plan and seat change operations.
 */
public final class PlanChangeApiViews {

    private PlanChangeApiViews() {
    }

    public record PlanChangeQuoteRequest(String targetPlanCode, Integer targetSeats, String effectiveAt) {
    }

    public record PlanChangeRequest(
            String idempotencyKey,
            String targetPlanCode,
            Integer targetSeats,
            String effectiveAt
    ) {
    }

    public record ProrationWindowView(
            String effectiveDate,
            String periodEnd,
            long totalDays,
            long remainingDays
    ) {
    }

    public record ProrationAmountsView(
            String unusedCredit,
            String proratedCharge,
            String netAmount,
            String creditApplied,
            String creditAdded,
            String amountDue
    ) {
    }

    public record PlanChangeQuoteView(
            String subscriptionId,
            String fromPlanCode,
            String toPlanCode,
            int fromSeats,
            int toSeats,
            @JsonUnwrapped ProrationWindowView window,
            @JsonUnwrapped ProrationAmountsView amounts
    ) {
    }

    public record PlanChangeView(
            String id,
            String idempotencyKey,
            @JsonUnwrapped PlanChangeQuoteView quote,
            String prorationInvoiceId,
            String appliedAt,
            boolean replayed
    ) {
    }
}
