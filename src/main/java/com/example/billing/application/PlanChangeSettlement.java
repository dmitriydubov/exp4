package com.example.billing.application;

import com.example.billing.domain.Invoice;
import com.example.billing.domain.InvoiceCalculator;
import com.example.billing.domain.InvoiceDraft;
import com.example.billing.domain.PlanChange;
import com.example.billing.domain.PlanChangeQuote;
import com.example.billing.domain.ProrationAmounts;
import java.time.Instant;

/**
 * Settles financial side effects (PRORATION invoice or credit earning) and audit events for a plan change.
 */
public class PlanChangeSettlement {

    private static final String ENTITY_INVOICE = "INVOICE";
    private static final String ENTITY_SUBSCRIPTION = "SUBSCRIPTION";

    private final InvoiceRepository invoices;
    private final CreditService credits;
    private final ServiceRuntime runtime;

    public PlanChangeSettlement(InvoiceRepository invoices, CreditService credits, ServiceRuntime runtime) {
        this.invoices = invoices;
        this.credits = credits;
        this.runtime = runtime;
    }

    PlanChange recordSettlement(ValidatedPlanChangeInput input, PlanChangeEvaluation eval) {
        Instant appliedAt = runtime.clock().instant();
        String planChangeId = runtime.ids().nextId();
        String prorationInvoiceId = settleMoney(eval, planChangeId, appliedAt);
        PlanChangeQuote q = eval.quote();
        runtime.audit().append(ENTITY_SUBSCRIPTION, eval.subscription().id(), "SUBSCRIPTION_PLAN_CHANGED",
                "fromPlan=" + q.fromPlanCode() + ",toPlan=" + q.toPlanCode()
                        + ",fromSeats=" + q.fromSeats() + ",toSeats=" + q.toSeats());
        return new PlanChange(planChangeId, input.idempotencyKey(), q, prorationInvoiceId, appliedAt);
    }

    private String settleMoney(PlanChangeEvaluation eval, String planChangeId, Instant appliedAt) {
        ProrationAmounts amounts = eval.quote().amounts();
        if (amounts.netAmount().isPositive()) {
            return issueProrationInvoice(eval, appliedAt);
        }
        if (amounts.netAmount().isNegative()) {
            credits.earnFromPlanChange(eval.account().id(), planChangeId, eval.subscription().id(), amounts.creditAdded());
        }
        return null;
    }

    private String issueProrationInvoice(PlanChangeEvaluation eval, Instant appliedAt) {
        InvoiceDraft draft = new InvoiceDraft(runtime.ids().nextId(), eval.subscription(), eval.effectiveInstant());
        Invoice raw = InvoiceCalculator.prorationInvoice(draft, eval.quote(), eval.currentPlan(), eval.targetPlan());
        Invoice settled = credits.applyToInvoice(raw, appliedAt);
        invoices.insert(settled);
        runtime.audit().append(ENTITY_INVOICE, settled.id(), "INVOICE_ISSUED", "kind=PRORATION,total=" + settled.total());
        return settled.id();
    }
}
