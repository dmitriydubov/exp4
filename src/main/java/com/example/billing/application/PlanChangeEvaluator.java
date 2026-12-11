package com.example.billing.application;

import com.example.billing.domain.Account;
import com.example.billing.domain.Plan;
import com.example.billing.domain.PlanChange;
import com.example.billing.domain.PlanChangeQuote;
import com.example.billing.domain.ProrationCalculator;
import com.example.billing.domain.ProrationInput;
import com.example.billing.domain.Subscription;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Evaluates ordered mid-cycle plan change eligibility guards and computes the proration quote.
 */
public class PlanChangeEvaluator {

    private final PlanRepository plans;
    private final InvoiceRepository invoices;
    private final UsageService usage;
    private final Clock clock;

    public PlanChangeEvaluator(PlanRepository plans, InvoiceRepository invoices, UsageService usage, Clock clock) {
        this.plans = plans;
        this.invoices = invoices;
        this.usage = usage;
        this.clock = clock;
    }

    ValidatedPlanChangeInput validateQuote(PlanChangeQuoteCommand cmd) {
        return PlanChangeValidator.validateQuote(cmd);
    }

    ValidatedPlanChangeInput validateApply(ApplyPlanChangeCommand cmd) {
        return PlanChangeValidator.validateApply(cmd);
    }

    PlanChangeResult verifyReplay(PlanChange existing, ValidatedPlanChangeInput input) {
        return PlanChangeValidator.verifyReplay(existing, input);
    }

    PlanChangeEvaluation evaluate(ValidatedPlanChangeInput input, Subscription sub, Account account) {
        Plan targetPlan = requirePlan(input.targetPlanCode());
        PlanChangeValidator.checkStatuses(sub, account);
        PlanChangeValidator.checkTargetPlanActive(sub, targetPlan);
        Plan currentPlan = requirePlan(sub.planCode());
        PlanChangeValidator.checkCycle(currentPlan, targetPlan);
        PlanChangeValidator.checkEffectiveChange(sub, targetPlan, input.targetSeats());
        Instant effectiveInstant = input.effectiveAt().orElseGet(clock::instant);
        LocalDate effectiveDate = PlanChangeValidator.resolveAndCheckDate(effectiveInstant, sub);
        PlanChangeValidator.checkNoOpenInvoices(invoices.findBySubscription(sub.id()));
        long usedUnits = usage.sumUsedUnits(sub.id(), sub.periodStart(), sub.periodEnd());
        PlanChangeValidator.checkQuota(usedUnits, targetPlan, input.targetSeats());
        PlanChangeQuote quote = ProrationCalculator.quote(
                new ProrationInput(sub, currentPlan, targetPlan, input.targetSeats(), effectiveDate, account.creditBalance()));
        return new PlanChangeEvaluation(sub, account, currentPlan, targetPlan, effectiveInstant, quote);
    }

    private Plan requirePlan(String code) {
        return plans.findByCode(code).orElseThrow(() -> BillingException.notFound(code));
    }
}
