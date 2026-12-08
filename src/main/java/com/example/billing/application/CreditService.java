package com.example.billing.application;

import com.example.billing.domain.Account;
import com.example.billing.domain.AccountStatus;
import com.example.billing.domain.CreditEntryType;
import com.example.billing.domain.CreditLedgerEntry;
import com.example.billing.domain.Invoice;
import com.example.billing.domain.InvoiceCalculator;
import com.example.billing.domain.Money;
import com.example.billing.domain.Subscription;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages organization credit balances, idempotent grants, invoice auto-application, and void restorations.
 */
public class CreditService {

    private static final String ENTITY_ACCOUNT = "ACCOUNT";

    private final AccountRepository accounts;
    private final CreditLedgerRepository ledger;
    private final ServiceRuntime runtime;

    public CreditService(AccountRepository accounts, CreditLedgerRepository ledger, ServiceRuntime runtime) {
        this.accounts = accounts;
        this.ledger = ledger;
        this.runtime = runtime;
    }

    @Transactional
    public CreditGrantResult grant(GrantCreditCommand cmd) {
        String key = InputValidator.requireKey(cmd.idempotencyKey(), "idempotencyKey");
        Money amount = ScalarValidator.requirePositiveMoney(cmd.amount(), "amount");
        String reason = InputValidator.requireReason(cmd.reason(), "reason");
        Account account = loadLockedAccount(InputValidator.requireKey(cmd.accountId(), "accountId"));
        Optional<CreditLedgerEntry> existing = ledger.findByGrantIdempotencyKey(account.id(), key);
        if (existing.isPresent()) {
            return verifyGrantReplay(existing.get(), amount, reason);
        }
        if (account.status() != AccountStatus.ACTIVE) {
            throw BillingException.unprocessable("ACCOUNT_SUSPENDED", account.id());
        }
        CreditLedgerEntry saved = applyBalanceDelta(account, amount,
                new LedgerDraft(key, CreditEntryType.GRANT, null, reason, runtime.clock().instant(), "amount=" + amount),
                "CREDITS_GRANTED");
        return new CreditGrantResult(saved, false);
    }

    public List<CreditLedgerEntry> listByAccount(String rawAccountId) {
        String accountId = InputValidator.requireKey(rawAccountId, "accountId");
        accounts.findById(accountId).orElseThrow(() -> BillingException.notFound(accountId));
        return ledger.findByAccount(accountId);
    }

    public Invoice applyToInvoice(Invoice rawInvoice, Instant at) {
        Account account = loadLockedAccount(rawInvoice.accountId());
        Invoice settled = InvoiceCalculator.applyCredit(rawInvoice, account.creditBalance());
        if (settled.creditApplied().isPositive()) {
            Money debit = Money.ZERO.subtract(settled.creditApplied());
            applyBalanceDelta(account, debit,
                    new LedgerDraft(null, CreditEntryType.INVOICE_APPLIED, settled.id(),
                            "Applied to invoice " + settled.id(), at,
                            "invoiceId=" + settled.id() + ",amount=" + settled.creditApplied()),
                    "CREDITS_APPLIED");
        }
        return settled;
    }

    public void restoreForVoidedInvoice(Invoice voidedInvoice, Instant at) {
        if (!voidedInvoice.creditApplied().isPositive()) {
            return;
        }
        Account account = loadLockedAccount(voidedInvoice.accountId());
        applyBalanceDelta(account, voidedInvoice.creditApplied(),
                new LedgerDraft(null, CreditEntryType.INVOICE_VOID_RESTORED, voidedInvoice.id(),
                        "Restored from voided invoice " + voidedInvoice.id(), at,
                        "invoiceId=" + voidedInvoice.id() + ",amount=" + voidedInvoice.creditApplied()),
                "CREDITS_RESTORED");
    }

    public void earnFromPlanChange(Subscription subscription, String planChangeId, Money creditAdded, Instant at) {
        Account account = loadLockedAccount(subscription.accountId());
        applyBalanceDelta(account, creditAdded,
                new LedgerDraft(null, CreditEntryType.PLAN_CHANGE_CREDIT, planChangeId,
                        "Proration credit for subscription " + subscription.id(), at,
                        "planChangeId=" + planChangeId + ",amount=" + creditAdded),
                "CREDITS_EARNED");
    }

    private Account loadLockedAccount(String accountId) {
        return accounts.findByIdForUpdate(accountId).orElseThrow(() -> BillingException.notFound(accountId));
    }

    private static CreditGrantResult verifyGrantReplay(CreditLedgerEntry existing, Money amount, String reason) {
        if (!existing.amount().equals(amount) || !existing.reason().equals(reason)) {
            throw BillingException.conflict("IDEMPOTENCY_CONFLICT", existing.idempotencyKey());
        }
        return new CreditGrantResult(existing, true);
    }

    private CreditLedgerEntry applyBalanceDelta(
            Account account,
            Money signedDelta,
            LedgerDraft draft,
            String eventType
    ) {
        Money balanceAfter = account.creditBalance().add(signedDelta);
        Money absolute = signedDelta.isNegative() ? Money.ZERO.subtract(signedDelta) : signedDelta;
        CreditLedgerEntry entry = new CreditLedgerEntry(
                runtime.ids().nextId(), account.id(), draft.idempotencyKey(), draft.type(),
                absolute, balanceAfter, draft.referenceId(), draft.reason(), draft.createdAt()
        );
        accounts.updateCreditBalance(account.id(), balanceAfter);
        ledger.insert(entry);
        runtime.audit().append(ENTITY_ACCOUNT, account.id(), eventType, draft.auditPrefix() + ",balanceAfter=" + balanceAfter);
        return entry;
    }

    private record LedgerDraft(
            String idempotencyKey,
            CreditEntryType type,
            String referenceId,
            String reason,
            Instant createdAt,
            String auditPrefix
    ) {
    }
}
