package com.example.billing.application;

import com.example.billing.domain.Account;
import com.example.billing.domain.PlanChange;
import com.example.billing.domain.PlanChangeQuote;
import com.example.billing.domain.Subscription;
import com.example.billing.domain.SubscriptionPolicy;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quotes, applies, and lists mid-cycle subscription plan and seat changes with strict idempotency.
 */
public class PlanChangeService {

    private final SubscriptionRepository subscriptions;
    private final AccountService accounts;
    private final PlanChangeRepository planChanges;
    private final PlanChangeEvaluator evaluator;
    private final PlanChangeSettlement settlement;

    public PlanChangeService(
            SubscriptionRepository subscriptions,
            AccountService accounts,
            PlanChangeRepository planChanges,
            PlanChangeEvaluator evaluator,
            PlanChangeSettlement settlement
    ) {
        this.subscriptions = subscriptions;
        this.accounts = accounts;
        this.planChanges = planChanges;
        this.evaluator = evaluator;
        this.settlement = settlement;
    }

    public PlanChangeQuote quote(PlanChangeQuoteCommand cmd) {
        ValidatedPlanChangeInput input = evaluator.validateQuote(cmd);
        Subscription sub = requireSubscription(input.subscriptionId());
        Account account = accounts.getById(sub.accountId());
        return evaluator.evaluate(input, sub, account).quote();
    }

    @Transactional
    public PlanChangeResult apply(ApplyPlanChangeCommand cmd) {
        ValidatedPlanChangeInput input = evaluator.validateApply(cmd);
        Subscription initial = requireSubscription(input.subscriptionId());
        Account account = accounts.lockById(initial.accountId());
        Subscription sub = requireSubscription(initial.id());
        Optional<PlanChange> existing = planChanges.findByIdempotencyKey(sub.id(), input.idempotencyKey());
        if (existing.isPresent()) {
            return evaluator.verifyReplay(existing.get(), input);
        }
        PlanChangeEvaluation eval = evaluator.evaluate(input, sub, account);
        Subscription updated = SubscriptionPolicy.withPlanAndSeats(sub, eval.targetPlan().code(), input.targetSeats());
        if (!subscriptions.update(updated, sub.version())) {
            throw BillingException.conflict("CONCURRENT_MODIFICATION", sub.id());
        }
        PlanChange saved = settlement.recordSettlement(input, eval);
        planChanges.insert(saved);
        return new PlanChangeResult(saved, false);
    }

    public List<PlanChange> listBySubscription(String rawSubscriptionId) {
        String id = InputValidator.requireKey(rawSubscriptionId, "subscriptionId");
        requireSubscription(id);
        return planChanges.findBySubscription(id);
    }

    private Subscription requireSubscription(String subscriptionId) {
        return subscriptions.findById(subscriptionId).orElseThrow(() -> BillingException.notFound(subscriptionId));
    }
}
