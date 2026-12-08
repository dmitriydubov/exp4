package com.example.billing.application;

import com.example.billing.domain.Account;
import com.example.billing.domain.AccountStatus;
import com.example.billing.domain.Invoice;
import com.example.billing.domain.InvoiceStatus;
import com.example.billing.domain.Plan;
import com.example.billing.domain.PlanChange;
import com.example.billing.domain.PlanChangeQuote;
import com.example.billing.domain.Subscription;
import com.example.billing.domain.SubscriptionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

/**
 * Enforces field validation, idempotent replay checks, and the ordered business guards for plan changes.
 */
final class PlanChangeValidator {

    private PlanChangeValidator() {
    }

    static ValidatedPlanChangeInput validateQuote(PlanChangeQuoteCommand cmd) {
        return validateTarget(null, cmd);
    }

    static ValidatedPlanChangeInput validateApply(ApplyPlanChangeCommand cmd) {
        String idempotencyKey = InputValidator.requireKey(cmd.idempotencyKey(), "idempotencyKey");
        return validateTarget(idempotencyKey,
                new PlanChangeQuoteCommand(cmd.subscriptionId(), cmd.targetPlanCode(), cmd.targetSeats(), cmd.effectiveAt()));
    }

    private static ValidatedPlanChangeInput validateTarget(String idempotencyKey, PlanChangeQuoteCommand cmd) {
        String targetPlanCode = InputValidator.requireCode(cmd.targetPlanCode(), "targetPlanCode");
        int targetSeats = ScalarValidator.requireSeats(cmd.targetSeats(), "targetSeats");
        Optional<Instant> effectiveAt = ScalarValidator.optionalInstant(cmd.effectiveAt(), "effectiveAt");
        String subscriptionId = InputValidator.requireKey(cmd.subscriptionId(), "subscriptionId");
        return new ValidatedPlanChangeInput(subscriptionId, idempotencyKey, targetPlanCode, targetSeats, effectiveAt);
    }

    static PlanChangeResult verifyReplay(PlanChange existing, ValidatedPlanChangeInput input) {
        PlanChangeQuote q = existing.quote();
        LocalDate storedDate = q.window().effectiveDate();
        LocalDate incomingDate = input.effectiveAt()
                .map(instant -> instant.atOffset(ZoneOffset.UTC).toLocalDate())
                .orElse(storedDate);
        List<Object> stored = List.of(q.toPlanCode(), q.toSeats(), storedDate);
        List<Object> incoming = List.of(input.targetPlanCode(), input.targetSeats(), incomingDate);
        if (!stored.equals(incoming)) {
            throw BillingException.conflict("IDEMPOTENCY_CONFLICT", existing.idempotencyKey());
        }
        return new PlanChangeResult(existing, true);
    }

    static void checkStatuses(Subscription sub, Account account) {
        if (sub.status() != SubscriptionStatus.ACTIVE) {
            throw BillingException.unprocessable("SUBSCRIPTION_NOT_ACTIVE", sub.status().name());
        }
        if (account.status() != AccountStatus.ACTIVE) {
            throw BillingException.unprocessable("ACCOUNT_SUSPENDED", account.id());
        }
    }

    static void checkTargetPlanActive(Subscription sub, Plan targetPlan) {
        if (!targetPlan.active() && !targetPlan.code().equals(sub.planCode())) {
            throw BillingException.unprocessable("PLAN_INACTIVE", targetPlan.code());
        }
    }

    static void checkCycle(Plan currentPlan, Plan targetPlan) {
        if (targetPlan.cycle() != currentPlan.cycle()) {
            throw BillingException.unprocessable(
                    "CYCLE_CHANGE_NOT_SUPPORTED", currentPlan.cycle().name() + "->" + targetPlan.cycle().name());
        }
    }

    static void checkEffectiveChange(Subscription sub, Plan targetPlan, int targetSeats) {
        if (targetPlan.code().equals(sub.planCode()) && targetSeats == sub.seats()) {
            throw BillingException.unprocessable("NO_EFFECTIVE_CHANGE", sub.id());
        }
    }

    static LocalDate resolveAndCheckDate(Instant effectiveInstant, Subscription sub) {
        LocalDate effectiveDate = effectiveInstant.atOffset(ZoneOffset.UTC).toLocalDate();
        if (effectiveDate.isBefore(sub.periodStart()) || !effectiveDate.isBefore(sub.periodEnd())) {
            throw BillingException.unprocessable("CHANGE_OUTSIDE_PERIOD", effectiveDate.toString());
        }
        return effectiveDate;
    }

    static void checkNoOpenInvoices(List<Invoice> subInvoices) {
        for (Invoice invoice : subInvoices) {
            if (invoice.status() == InvoiceStatus.OPEN) {
                throw BillingException.unprocessable("UNPAID_INVOICE_EXISTS", invoice.id());
            }
        }
    }

    static void checkQuota(long usedUnits, Plan targetPlan, int targetSeats) {
        long newIncluded = Math.multiplyExact(targetPlan.includedUnits(), targetSeats);
        if (usedUnits > newIncluded) {
            throw BillingException.unprocessable("QUOTA_ALREADY_EXCEEDED", String.valueOf(usedUnits));
        }
    }
}
