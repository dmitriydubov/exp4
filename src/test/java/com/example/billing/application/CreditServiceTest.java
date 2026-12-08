package com.example.billing.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.billing.domain.Account;
import com.example.billing.domain.CreditEntryType;
import com.example.billing.domain.CreditLedgerEntry;
import com.example.billing.domain.Invoice;
import com.example.billing.domain.InvoiceStatus;
import com.example.billing.domain.Money;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class CreditServiceTest {

    @Test
    void grantsCreditsIdempotentlyPreservesHistoricalBalanceAndEnforcesGuards() {
        BillingTestFixture fx = new BillingTestFixture();
        Account acc = fx.accountService.create(new CreateAccountCommand("org-c1", "Credit Org"));
        assertEquals(Money.ZERO, acc.creditBalance());

        CreditGrantResult first = fx.creditService.grant(
                new GrantCreditCommand(acc.id(), "g-1", "50.00", "  SLA compensation  "));
        assertFalse(first.replayed());
        assertEquals(CreditEntryType.GRANT, first.entry().type());
        assertEquals(Money.parse("50.00"), first.entry().amount());
        assertEquals(Money.parse("50.00"), first.entry().balanceAfter());
        assertNull(first.entry().referenceId());
        assertEquals("SLA compensation", first.entry().reason());

        CreditGrantResult second = fx.creditService.grant(
                new GrantCreditCommand(acc.id(), "g-2", "15.00", "Bonus"));
        assertEquals(Money.parse("65.00"), second.entry().balanceAfter());
        assertEquals(Money.parse("65.00"), fx.accountService.suspend(acc.id()).creditBalance());
        assertEquals(Money.parse("65.00"), fx.accountService.getById(acc.id()).creditBalance());

        CreditGrantResult replay = fx.creditService.grant(
                new GrantCreditCommand(acc.id(), "g-1", "50", "SLA compensation"));
        assertTrue(replay.replayed());
        assertEquals(first.entry().id(), replay.entry().id());
        assertEquals(Money.parse("50.00"), replay.entry().balanceAfter());

        BillingException amtConflict = assertThrows(BillingException.class, () ->
                fx.creditService.grant(new GrantCreditCommand(acc.id(), "g-1", "51.00", "SLA compensation")));
        assertEquals("IDEMPOTENCY_CONFLICT", amtConflict.code());
        assertEquals("g-1", amtConflict.detail());

        BillingException reasonConflict = assertThrows(BillingException.class, () ->
                fx.creditService.grant(new GrantCreditCommand(acc.id(), "g-1", "50.00", "Different")));
        assertEquals("IDEMPOTENCY_CONFLICT", reasonConflict.code());

        BillingException suspended = assertThrows(BillingException.class, () ->
                fx.creditService.grant(new GrantCreditCommand(acc.id(), "g-3", "5.00", "Blocked")));
        assertEquals("ACCOUNT_SUSPENDED", suspended.code());
        assertEquals(acc.id(), suspended.detail());

        assertEquals(2, fx.creditService.listByAccount(acc.id()).size());
        assertEquals(BillingException.Kind.NOT_FOUND, assertThrows(BillingException.class,
                () -> fx.creditService.listByAccount("missing")).kind());
        assertEquals(BillingException.Kind.NOT_FOUND, assertThrows(BillingException.class,
                () -> fx.creditService.grant(new GrantCreditCommand("missing", "k", "1.00", "r"))).kind());
    }

    @Test
    void appliesCreditsAcrossInvoicesClosePeriodAndRestoresOnVoid() {
        BillingTestFixture fx = new BillingTestFixture();
        fx.planService.create(new CreatePlanCommand("PRO", "Pro", "GROWTH", "MONTHLY", "45.00", 500L, "0.10"));
        Account acc = fx.accountService.create(new CreateAccountCommand("org-c2", "Settle Org"));
        fx.creditService.grant(new GrantCreditCommand(acc.id(), "g-sub", "35.00", "Prepaid"));

        SubscriptionCreationResult created = fx.subscriptionService.create(
                new CreateSubscriptionCommand(acc.id(), "PRO", 2, "2027-03-01"));
        Invoice initial = created.initialInvoice();
        assertEquals(Money.parse("35.00"), initial.creditApplied());
        assertEquals(Money.parse("55.00"), initial.total());
        assertEquals(InvoiceStatus.OPEN, initial.status());
        assertNull(initial.paidAt());
        assertEquals(Money.ZERO, fx.accountService.getById(acc.id()).creditBalance());

        Invoice voided = fx.invoiceService.voidInvoice(initial.id());
        assertEquals(InvoiceStatus.VOID, voided.status());
        assertEquals(Money.parse("35.00"), fx.accountService.getById(acc.id()).creditBalance());

        fx.creditService.grant(new GrantCreditCommand(acc.id(), "g-close", "25.00", "Extra"));
        fx.usageService.record(new RecordUsageCommand(
                created.subscription().id(), "u-1", "API", 1250L, "2027-03-15T12:00:00Z"));
        fx.setNow(Instant.parse("2027-04-02T10:00:00Z"));

        fx.setForceSubscriptionUpdateConflict(true);
        assertEquals("CONCURRENT_MODIFICATION", assertThrows(BillingException.class,
                () -> fx.invoiceService.closePeriod(created.subscription().id())).code());
        assertEquals(Money.parse("60.00"), fx.accountService.getById(acc.id()).creditBalance());
        fx.setForceSubscriptionUpdateConflict(false);

        PeriodCloseResult closed = fx.invoiceService.closePeriod(created.subscription().id());
        Invoice overage = closed.overageInvoice().orElseThrow();
        Invoice renewal = closed.renewalInvoice();
        assertEquals(Money.parse("25.00"), overage.creditApplied());
        assertEquals(Money.ZERO, overage.total());
        assertEquals(InvoiceStatus.PAID, overage.status());
        assertEquals(overage.issuedAt(), overage.paidAt());
        assertEquals(Money.parse("35.00"), renewal.creditApplied());
        assertEquals(Money.parse("55.00"), renewal.total());
        assertEquals(InvoiceStatus.OPEN, renewal.status());

        List<CreditLedgerEntry> entries = fx.creditService.listByAccount(acc.id());
        assertEquals(6, entries.size());
        assertEquals(CreditEntryType.INVOICE_APPLIED, entries.get(1).type());
        assertEquals(Money.parse("35.00"), entries.get(1).amount());
        assertEquals(Money.ZERO, entries.get(1).balanceAfter());
        assertEquals(initial.id(), entries.get(1).referenceId());
        assertEquals(CreditEntryType.INVOICE_VOID_RESTORED, entries.get(2).type());
        assertEquals(Money.parse("35.00"), entries.get(2).amount());
        assertEquals(Money.parse("35.00"), entries.get(2).balanceAfter());
        assertEquals(CreditEntryType.INVOICE_APPLIED, entries.get(4).type());
        assertEquals(Money.parse("25.00"), entries.get(4).amount());
        assertEquals(Money.parse("35.00"), entries.get(4).balanceAfter());
        assertEquals(overage.id(), entries.get(4).referenceId());
        assertEquals(CreditEntryType.INVOICE_APPLIED, entries.get(5).type());
        assertEquals(Money.parse("35.00"), entries.get(5).amount());
        assertEquals(Money.ZERO, entries.get(5).balanceAfter());
        assertEquals(renewal.id(), entries.get(5).referenceId());
    }

    @Test
    void skipsCreditRestorationWhenVoidedInvoiceHadNoAppliedCredit() {
        BillingTestFixture fx = new BillingTestFixture();
        fx.planService.create(new CreatePlanCommand("BASIC", "Basic", "STARTER", "MONTHLY", "30.00", 200L, "0.10"));
        Account acc = fx.accountService.create(new CreateAccountCommand("org-no-credit", "Zero Credit Org"));
        Invoice initial = fx.subscriptionService.create(
                new CreateSubscriptionCommand(acc.id(), "BASIC", 1, "2027-03-01")).initialInvoice();

        Invoice voided = fx.invoiceService.voidInvoice(initial.id());
        assertEquals(InvoiceStatus.VOID, voided.status());
        assertEquals(Money.ZERO, voided.creditApplied());
        assertEquals(Money.ZERO, fx.accountService.getById(acc.id()).creditBalance());
        assertTrue(fx.creditService.listByAccount(acc.id()).isEmpty());
        assertEquals(1, fx.auditService.listByEntity("ACCOUNT", acc.id()).size());
    }
}
