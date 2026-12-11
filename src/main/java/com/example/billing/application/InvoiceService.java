package com.example.billing.application;

import com.example.billing.domain.Invoice;
import com.example.billing.domain.InvoiceCalculator;
import com.example.billing.domain.InvoiceDraft;
import com.example.billing.domain.InvoiceStatus;
import com.example.billing.domain.Plan;
import com.example.billing.domain.Subscription;
import com.example.billing.domain.SubscriptionPolicy;
import com.example.billing.domain.SubscriptionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * Closes billing periods and settles or voids invoices.
 */
public class InvoiceService {

    private static final String ENTITY_INVOICE = "INVOICE";
    private static final String ENTITY_SUBSCRIPTION = "SUBSCRIPTION";

    private final InvoiceRepository invoices;
    private final SubscriptionRepository subscriptions;
    private final AccountService accounts;
    private final PlanService plans;
    private final UsageService usage;
    private final CreditService credits;
    private final ServiceRuntime runtime;

    public InvoiceService(
            InvoiceRepository invoices,
            SubscriptionRepository subscriptions,
            AccountService accounts,
            PlanService plans,
            UsageService usage,
            CreditService credits,
            ServiceRuntime runtime
    ) {
        this.invoices = invoices;
        this.subscriptions = subscriptions;
        this.accounts = accounts;
        this.plans = plans;
        this.usage = usage;
        this.credits = credits;
        this.runtime = runtime;
    }

    @Transactional
    public PeriodCloseResult closePeriod(String rawSubscriptionId) {
        Subscription current = loadActiveForClose(rawSubscriptionId);
        Plan plan = plans.getByCode(current.planCode());
        Instant now = runtime.clock().instant();
        long used = usage.sumUsedUnits(current.id(), current.periodStart(), current.periodEnd());
        Subscription advanced = SubscriptionPolicy.advancePeriod(current, plan.cycle());
        if (!subscriptions.update(advanced, current.version())) {
            throw BillingException.conflict("CONCURRENT_MODIFICATION", current.id());
        }
        Optional<Invoice> overage = issueOverageIfAny(current, plan, used, now);
        Invoice rawRenewal = InvoiceCalculator.recurringInvoice(new InvoiceDraft(runtime.ids().nextId(), advanced, now), plan);
        Invoice renewal = credits.applyToInvoice(rawRenewal, now);
        invoices.insert(renewal);
        runtime.audit().append(ENTITY_SUBSCRIPTION, advanced.id(), "PERIOD_CLOSED", "nextPeriodStart=" + advanced.periodStart());
        runtime.audit().append(ENTITY_INVOICE, renewal.id(), "INVOICE_ISSUED", "kind=RECURRING,total=" + renewal.total());
        return new PeriodCloseResult(advanced, renewal, overage);
    }

    public Invoice getById(String rawId) {
        String id = InputValidator.requireKey(rawId, "invoiceId");
        return invoices.findById(id).orElseThrow(() -> BillingException.notFound(id));
    }

    public List<Invoice> listByAccount(String rawAccountId) {
        String accountId = accounts.getById(rawAccountId).id();
        return invoices.findByAccount(accountId);
    }

    @Transactional
    public Invoice pay(String rawInvoiceId) {
        Invoice current = requireOpenInvoice(rawInvoiceId);
        Instant now = runtime.clock().instant();
        Invoice paid = InvoiceCalculator.markPaid(current, now);
        invoices.updateStatus(paid.id(), InvoiceStatus.PAID, now);
        runtime.audit().append(ENTITY_INVOICE, paid.id(), "INVOICE_PAID", "total=" + paid.total());
        return paid;
    }

    @Transactional
    public Invoice voidInvoice(String rawInvoiceId) {
        Invoice current = requireOpenInvoice(rawInvoiceId);
        Invoice voided = InvoiceCalculator.markVoid(current);
        invoices.updateStatus(voided.id(), InvoiceStatus.VOID, null);
        credits.restoreForVoidedInvoice(voided, runtime.clock().instant());
        runtime.audit().append(ENTITY_INVOICE, voided.id(), "INVOICE_VOIDED", "total=" + voided.total());
        return voided;
    }

    private Subscription loadActiveForClose(String rawSubscriptionId) {
        String id = InputValidator.requireKey(rawSubscriptionId, "subscriptionId");
        Subscription initial = findSubscription(id);
        accounts.lockById(initial.accountId());
        Subscription current = findSubscription(id);
        if (current.status() != SubscriptionStatus.ACTIVE) {
            throw BillingException.unprocessable("SUBSCRIPTION_NOT_ACTIVE", current.status().name());
        }
        LocalDate today = runtime.clock().instant().atOffset(ZoneOffset.UTC).toLocalDate();
        if (today.isBefore(current.periodEnd())) {
            throw BillingException.unprocessable("PERIOD_NOT_ENDED", current.periodEnd().toString());
        }
        return current;
    }

    private Subscription findSubscription(String id) {
        return subscriptions.findById(id).orElseThrow(() -> BillingException.notFound(id));
    }

    private Optional<Invoice> issueOverageIfAny(Subscription current, Plan plan, long used, Instant now) {
        InvoiceDraft draft = new InvoiceDraft(runtime.ids().nextId(), current, now);
        Optional<Invoice> raw = InvoiceCalculator.overageInvoice(draft, plan, used);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        Invoice issued = credits.applyToInvoice(raw.get(), now);
        invoices.insert(issued);
        runtime.audit().append(ENTITY_INVOICE, issued.id(), "INVOICE_ISSUED", "kind=OVERAGE,total=" + issued.total());
        return Optional.of(issued);
    }

    private Invoice requireOpenInvoice(String rawInvoiceId) {
        Invoice initial = getById(rawInvoiceId);
        accounts.lockById(initial.accountId());
        Invoice current = getById(initial.id());
        if (current.status() != InvoiceStatus.OPEN) {
            throw BillingException.unprocessable("INVOICE_NOT_OPEN", current.status().name());
        }
        return current;
    }
}
