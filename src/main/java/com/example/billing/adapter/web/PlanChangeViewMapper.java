package com.example.billing.adapter.web;

import com.example.billing.adapter.web.PlanChangeApiViews.PlanChangeQuoteView;
import com.example.billing.adapter.web.PlanChangeApiViews.PlanChangeView;
import com.example.billing.adapter.web.PlanChangeApiViews.ProrationAmountsView;
import com.example.billing.adapter.web.PlanChangeApiViews.ProrationWindowView;
import com.example.billing.application.PlanChangeResult;
import com.example.billing.domain.PlanChange;
import com.example.billing.domain.PlanChangeQuote;
import com.example.billing.domain.ProrationAmounts;
import com.example.billing.domain.ProrationWindow;

/**
 * Maps plan change quotes, apply results, and history records to HTTP JSON views.
 */
public final class PlanChangeViewMapper {

    private PlanChangeViewMapper() {
    }

    public static PlanChangeQuoteView toQuoteView(PlanChangeQuote quote) {
        return new PlanChangeQuoteView(
                quote.subscriptionId(),
                quote.fromPlanCode(),
                quote.toPlanCode(),
                quote.fromSeats(),
                quote.toSeats(),
                toWindowView(quote.window()),
                toAmountsView(quote.amounts())
        );
    }

    public static PlanChangeView toApplyView(PlanChangeResult result) {
        return buildView(result.planChange(), result.replayed());
    }

    public static PlanChangeView toHistoryView(PlanChange change) {
        return buildView(change, false);
    }

    private static PlanChangeView buildView(PlanChange pc, boolean replayed) {
        return new PlanChangeView(
                pc.id(),
                pc.idempotencyKey(),
                toQuoteView(pc.quote()),
                pc.prorationInvoiceId(),
                pc.appliedAt().toString(),
                replayed
        );
    }

    private static ProrationWindowView toWindowView(ProrationWindow w) {
        return new ProrationWindowView(
                w.effectiveDate().toString(),
                w.periodEnd().toString(),
                w.totalDays(),
                w.remainingDays()
        );
    }

    private static ProrationAmountsView toAmountsView(ProrationAmounts a) {
        return new ProrationAmountsView(
                a.unusedCredit().toString(),
                a.proratedCharge().toString(),
                a.netAmount().toString(),
                a.creditApplied().toString(),
                a.creditAdded().toString(),
                a.amountDue().toString()
        );
    }
}
