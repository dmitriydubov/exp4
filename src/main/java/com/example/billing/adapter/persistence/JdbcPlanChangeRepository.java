package com.example.billing.adapter.persistence;

import com.example.billing.adapter.persistence.OwnedLedgerJdbcSupport.OwnerTable;
import com.example.billing.application.PlanChangeRepository;
import com.example.billing.domain.PlanChange;
import com.example.billing.domain.PlanChangeQuote;
import com.example.billing.domain.ProrationAmounts;
import com.example.billing.domain.ProrationWindow;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Relational persistence adapter for ordered mid-cycle subscription plan change records.
 */
public class JdbcPlanChangeRepository implements PlanChangeRepository {

    private static final OwnerTable TABLE = new OwnerTable(
            "id, subscription_id, idempotency_key, from_plan_code, to_plan_code, from_seats, to_seats, "
            + "effective_date, period_end, total_days, remaining_days, unused_credit, prorated_charge, "
            + "net_amount, credit_applied, credit_added, amount_due, proration_invoice_id, applied_at"
            + " FROM plan_changes",
            "subscription_id"
    );

    private final OwnedLedgerJdbcSupport<PlanChange> support;

    public JdbcPlanChangeRepository(JdbcClient jdbc) {
        this.support = new OwnedLedgerJdbcSupport<>(jdbc, "plan_changes", TABLE, JdbcPlanChangeRepository::mapPlanChange);
    }

    @Override
    public Optional<PlanChange> findByIdempotencyKey(String subscriptionId, String idempotencyKey) {
        return support.findByOwnerAndKey(subscriptionId, idempotencyKey);
    }

    @Override
    public void insert(PlanChange pc) {
        PlanChangeQuote q = pc.quote();
        ProrationWindow w = q.window();
        ProrationAmounts a = q.amounts();
        Map<String, Object> row = JdbcRepositorySupport.params(
                "id", pc.id(), "subscription_id", q.subscriptionId(), "idempotency_key", pc.idempotencyKey(),
                "from_plan_code", q.fromPlanCode(), "to_plan_code", q.toPlanCode(),
                "from_seats", q.fromSeats(), "to_seats", q.toSeats(),
                "effective_date", w.effectiveDate(), "period_end", w.periodEnd(),
                "total_days", w.totalDays(), "remaining_days", w.remainingDays(),
                "unused_credit", a.unusedCredit().asBigDecimal(), "prorated_charge", a.proratedCharge().asBigDecimal(),
                "net_amount", a.netAmount().asBigDecimal(), "credit_applied", a.creditApplied().asBigDecimal(),
                "credit_added", a.creditAdded().asBigDecimal(), "amount_due", a.amountDue().asBigDecimal(),
                "proration_invoice_id", pc.prorationInvoiceId(), "applied_at", JdbcRepositorySupport.toUtc(pc.appliedAt())
        );
        support.insertNamed(row);
    }

    @Override
    public List<PlanChange> findBySubscription(String subscriptionId) {
        return support.listByOwner(subscriptionId);
    }

    private static PlanChange mapPlanChange(JdbcRowReader row) throws SQLException {
        ProrationWindow window = new ProrationWindow(
                row.date("effective_date"), row.date("period_end"),
                row.longValue("total_days"), row.longValue("remaining_days")
        );
        ProrationAmounts amounts = new ProrationAmounts(
                row.money("unused_credit"), row.money("prorated_charge"),
                row.money("net_amount"), row.money("credit_applied"),
                row.money("credit_added"), row.money("amount_due")
        );
        PlanChangeQuote quote = new PlanChangeQuote(
                row.text("subscription_id"), row.text("from_plan_code"), row.text("to_plan_code"),
                row.intValue("from_seats"), row.intValue("to_seats"), window, amounts
        );
        return new PlanChange(
                row.text("id"), row.text("idempotency_key"), quote,
                row.text("proration_invoice_id"), row.instant("applied_at")
        );
    }
}
