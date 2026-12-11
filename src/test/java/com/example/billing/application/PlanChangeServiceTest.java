package com.example.billing.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.billing.domain.Account;
import com.example.billing.domain.AuditEvent;
import com.example.billing.domain.CreditEntryType;
import com.example.billing.domain.Invoice;
import com.example.billing.domain.InvoiceKind;
import com.example.billing.domain.InvoiceStatus;
import com.example.billing.domain.Money;
import com.example.billing.domain.PlanChangeQuote;
import com.example.billing.domain.Subscription;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlanChangeServiceTest {

    @Test
    void quotesAndAppliesUpgradeDowngradeNeutralAndIdempotentReplay() {
        BillingTestFixture fx = new BillingTestFixture();
        fx.setNow(Instant.parse("2027-04-01T08:00:00Z"));
        fx.planService.create(new CreatePlanCommand("START", "Start", "STARTER", "MONTHLY", "30.00", 500L, "0.10"));
        fx.planService.create(new CreatePlanCommand("PRO", "Pro", "GROWTH", "MONTHLY", "60.00", 1000L, "0.05"));
        Account acc = fx.accountService.create(new CreateAccountCommand("org-pc", "PC Org"));
        SubscriptionCreationResult created = fx.subscriptionService.create(
                new CreateSubscriptionCommand(acc.id(), "START", 2, "2027-04-01"));
        Subscription sub = created.subscription();
        fx.invoiceService.pay(created.initialInvoice().id());
        fx.creditService.grant(new GrantCreditCommand(acc.id(), "g-1", "15.00", "Credit"));

        PlanChangeQuote q = fx.planChangeService.quote(
                new PlanChangeQuoteCommand(sub.id(), "pro", 2, "2027-04-16T10:00:00Z"));
        assertEquals(Money.parse("30.00"), q.amounts().netAmount());
        assertEquals(Money.parse("15.00"), q.amounts().creditApplied());
        assertEquals(Money.parse("15.00"), q.amounts().amountDue());
        assertEquals("START", fx.subscriptionService.getById(sub.id()).planCode());
        assertEquals(Money.parse("15.00"), fx.accountService.getById(acc.id()).creditBalance());

        Instant applyTime = Instant.parse("2027-04-18T09:00:00Z");
        fx.setNow(applyTime);
        PlanChangeResult up = fx.planChangeService.apply(
                new ApplyPlanChangeCommand(sub.id(), "pc-1", "pro", 2, "2027-04-16T10:00:00Z"));
        assertFalse(up.replayed());
        assertEquals(applyTime, up.planChange().appliedAt());
        assertNotNull(up.planChange().prorationInvoiceId());
        Invoice prInv = fx.invoiceService.getById(up.planChange().prorationInvoiceId());
        assertEquals(InvoiceKind.PRORATION, prInv.kind());
        assertEquals(Instant.parse("2027-04-16T10:00:00Z"), prInv.issuedAt());
        assertEquals(InvoiceStatus.OPEN, prInv.status());
        assertEquals(Money.parse("15.00"), prInv.creditApplied());
        assertEquals(Money.parse("15.00"), prInv.total());
        assertEquals("PRO", fx.subscriptionService.getById(sub.id()).planCode());
        assertEquals(2L, fx.subscriptionService.getById(sub.id()).version());
        assertEquals("INVOICE_ISSUED", fx.auditService.listByEntity("INVOICE", prInv.id()).get(0).eventType());
        assertEquals("SUBSCRIPTION_PLAN_CHANGED",
                fx.auditService.listByEntity("SUBSCRIPTION", sub.id()).get(1).eventType());

        fx.setNow(Instant.parse("2027-04-20T09:00:00Z"));
        PlanChangeResult replayNull = fx.planChangeService.apply(
                new ApplyPlanChangeCommand(sub.id(), "pc-1", "PRO", 2, null));
        assertTrue(replayNull.replayed());
        assertEquals(up.planChange().id(), replayNull.planChange().id());
        PlanChangeResult replaySameDay = fx.planChangeService.apply(
                new ApplyPlanChangeCommand(sub.id(), "pc-1", "pro", 2, "2027-04-16T23:59:59Z"));
        assertTrue(replaySameDay.replayed());

        assertEquals("IDEMPOTENCY_CONFLICT", assertThrows(BillingException.class, () ->
                fx.planChangeService.apply(new ApplyPlanChangeCommand(sub.id(), "pc-1", "MISSING", 2, null))).code());
        assertEquals("IDEMPOTENCY_CONFLICT", assertThrows(BillingException.class, () ->
                fx.planChangeService.apply(new ApplyPlanChangeCommand(sub.id(), "pc-1", "PRO", 3, null))).code());
        assertEquals("IDEMPOTENCY_CONFLICT", assertThrows(BillingException.class, () ->
                fx.planChangeService.apply(
                        new ApplyPlanChangeCommand(sub.id(), "pc-1", "PRO", 2, "2027-04-17T00:00:00Z"))).code());

        fx.invoiceService.pay(prInv.id());
        PlanChangeResult neutral = fx.planChangeService.apply(
                new ApplyPlanChangeCommand(sub.id(), "pc-2", "START", 4, "2027-04-16T10:00:00Z"));
        assertNull(neutral.planChange().prorationInvoiceId());
        assertEquals(Money.ZERO, neutral.planChange().quote().amounts().netAmount());
        assertEquals(Money.ZERO, fx.accountService.getById(acc.id()).creditBalance());

        PlanChangeResult down = fx.planChangeService.apply(
                new ApplyPlanChangeCommand(sub.id(), "pc-3", "START", 2, "2027-04-16T10:00:00Z"));
        assertNull(down.planChange().prorationInvoiceId());
        assertEquals(Money.parse("30.00"), down.planChange().quote().amounts().creditAdded());
        assertEquals(Money.parse("30.00"), fx.accountService.getById(acc.id()).creditBalance());
        var creditEntry = fx.creditService.listByAccount(acc.id()).get(2);
        assertEquals(CreditEntryType.PLAN_CHANGE_CREDIT, creditEntry.type());
        assertEquals(down.planChange().appliedAt(), creditEntry.createdAt());
        List<AuditEvent> accAudit = fx.auditService.listByEntity("ACCOUNT", acc.id());
        assertEquals("CREDITS_EARNED", accAudit.get(accAudit.size() - 1).eventType());
        assertEquals(3, fx.planChangeService.listBySubscription(sub.id()).size());
    }

    @Test
    void enforcesStrictTwelveStepRefusalOrderAndVersionConflict() {
        BillingTestFixture fx = new BillingTestFixture();
        fx.setNow(Instant.parse("2027-04-16T10:00:00Z"));
        fx.planService.create(new CreatePlanCommand("START", "Start", "STARTER", "MONTHLY", "30.00", 500L, "0.10"));
        fx.planService.create(new CreatePlanCommand("PRO", "Pro", "GROWTH", "MONTHLY", "60.00", 1000L, "0.05"));
        fx.planService.create(new CreatePlanCommand("SMALL", "Small", "STARTER", "MONTHLY", "20.00", 300L, "0.10"));
        fx.planService.create(new CreatePlanCommand("ANN", "Annual", "GROWTH", "ANNUAL", "300.00", 1000L, "0.05"));
        fx.planService.create(new CreatePlanCommand("ARCH", "Arch", "GROWTH", "ANNUAL", "300.00", 1000L, "0.05"));
        fx.planService.deactivate("ARCH");
        Account acc = fx.accountService.create(new CreateAccountCommand("org-err", "Err Org"));
        SubscriptionCreationResult created = fx.subscriptionService.create(
                new CreateSubscriptionCommand(acc.id(), "START", 2, "2027-04-01"));
        Subscription sub = created.subscription();

        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand("missing", "", 2, null)),
                "VALIDATION", "targetPlanCode");
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand("missing", "PRO", 2, null)),
                "NOT_FOUND", "missing");
        assertCode(() -> fx.planChangeService.listBySubscription("missing"), "NOT_FOUND", "missing");
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "no_plan", 2, null)),
                "NOT_FOUND", "NO_PLAN");

        fx.subscriptionService.pause(sub.id());
        fx.accountService.suspend(acc.id());
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "ARCH", 2, null)),
                "SUBSCRIPTION_NOT_ACTIVE", "PAUSED");
        fx.subscriptionService.resume(sub.id());
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "ARCH", 2, null)),
                "ACCOUNT_SUSPENDED", acc.id());
        fx.accountService.activate(acc.id());
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "ARCH", 2, null)),
                "PLAN_INACTIVE", "ARCH");
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "ANN", 2, "2027-03-01T00:00:00Z")),
                "CYCLE_CHANGE_NOT_SUPPORTED", "MONTHLY->ANNUAL");
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "START", 2, "2027-05-01T00:00:00Z")),
                "NO_EFFECTIVE_CHANGE", sub.id());
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "PRO", 2, "2027-03-31T23:59:59Z")),
                "CHANGE_OUTSIDE_PERIOD", "2027-03-31");
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "PRO", 2, "2027-05-01T00:00:00Z")),
                "CHANGE_OUTSIDE_PERIOD", "2027-05-01");
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "SMALL", 2, null)),
                "UNPAID_INVOICE_EXISTS", created.initialInvoice().id());

        fx.invoiceService.pay(created.initialInvoice().id());
        fx.usageService.record(new RecordUsageCommand(sub.id(), "u-q", "API", 600L, "2027-04-10T10:00:00Z"));
        assertEquals(LocalDate.of(2027, 4, 16), fx.planChangeService.quote(
                new PlanChangeQuoteCommand(sub.id(), "SMALL", 2, null)).window().effectiveDate());
        fx.usageService.record(new RecordUsageCommand(sub.id(), "u-q2", "API", 1L, "2027-04-11T10:00:00Z"));
        assertCode(() -> fx.planChangeService.quote(new PlanChangeQuoteCommand(sub.id(), "SMALL", 2, null)),
                "QUOTA_ALREADY_EXCEEDED", "601");

        fx.planService.deactivate("START");
        assertEquals(3, fx.planChangeService.quote(
                new PlanChangeQuoteCommand(sub.id(), "START", 3, null)).toSeats());

        fx.setForceSubscriptionUpdateConflict(true);
        assertCode(() -> fx.planChangeService.apply(new ApplyPlanChangeCommand(sub.id(), "k-race", "START", 3, null)),
                "CONCURRENT_MODIFICATION", sub.id());
    }

    private static void assertCode(Runnable action, String expectedCode, String expectedDetail) {
        BillingException ex = assertThrows(BillingException.class, action::run);
        assertEquals(expectedCode, ex.code());
        assertEquals(expectedDetail, ex.detail());
    }
}
