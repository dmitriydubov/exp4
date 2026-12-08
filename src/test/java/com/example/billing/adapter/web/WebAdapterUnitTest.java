package com.example.billing.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.billing.adapter.web.ApiViews.AccountRequest;
import com.example.billing.adapter.web.ApiViews.AccountView;
import com.example.billing.adapter.web.ApiViews.ErrorView;
import com.example.billing.adapter.web.ApiViews.InvoiceView;
import com.example.billing.adapter.web.ApiViews.PeriodCloseView;
import com.example.billing.adapter.web.ApiViews.PlanRequest;
import com.example.billing.adapter.web.ApiViews.PlanView;
import com.example.billing.adapter.web.ApiViews.SubscriptionCreatedView;
import com.example.billing.adapter.web.ApiViews.SubscriptionRequest;
import com.example.billing.adapter.web.ApiViews.UsageRequest;
import com.example.billing.adapter.web.ApiViews.UsageView;
import com.example.billing.application.BillingException;
import com.example.billing.application.BillingTestFixture;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;

class WebAdapterUnitTest {

    @Test
    void exercisesControllersAndViewMappersDirectly() {
        BillingTestFixture fx = new BillingTestFixture();
        PlanController planCtrl = new PlanController(fx.planService);
        AccountController accountCtrl = new AccountController(fx.accountService, fx.invoiceService);
        SubscriptionController subCtrl = new SubscriptionController(fx.subscriptionService, fx.invoiceService);
        UsageController usageCtrl = new UsageController(fx.usageService);
        InvoiceController invCtrl = new InvoiceController(fx.invoiceService);
        AuditController auditCtrl = new AuditController(fx.auditService);

        ResponseEntity<PlanView> planResp = planCtrl.create(
                new PlanRequest("pro", "Pro Plan", "GROWTH", "MONTHLY", "30.00", 100L, "0.25"));
        assertEquals(HttpStatus.CREATED, planResp.getStatusCode());
        assertEquals("PRO", planResp.getBody().code());
        assertEquals("PRO", planCtrl.get("pro").code());
        assertEquals(1, planCtrl.list(true).size());

        ResponseEntity<AccountView> accResp = accountCtrl.create(new AccountRequest("ext-1", "Client A"));
        assertEquals(HttpStatus.CREATED, accResp.getStatusCode());
        String accId = accResp.getBody().id();
        assertEquals("ACTIVE", accountCtrl.get(accId).status());
        assertEquals("SUSPENDED", accountCtrl.transition(accId, "suspend").status());
        assertEquals("ACTIVE", accountCtrl.transition(accId, "activate").status());

        ResponseEntity<SubscriptionCreatedView> subResp = subCtrl.create(
                new SubscriptionRequest(accId, "PRO", 2, "2027-03-01"));
        assertEquals(HttpStatus.CREATED, subResp.getStatusCode());
        String subId = subResp.getBody().subscription().id();
        String firstInvId = subResp.getBody().initialInvoice().id();
        assertNull(subResp.getBody().initialInvoice().paidAt());
        assertEquals("60.00", subResp.getBody().initialInvoice().lines().get(0).amount());
        assertEquals("ACTIVE", subCtrl.get(subId).status());

        ResponseEntity<UsageView> u1 = usageCtrl.record(
                subId, new UsageRequest("k1", "API", 120L, "2027-03-05T10:00:00Z"));
        assertEquals(HttpStatus.CREATED, u1.getStatusCode());
        assertFalse(u1.getBody().replayed());

        ResponseEntity<UsageView> u1Replay = usageCtrl.record(
                subId, new UsageRequest("k1", "API", 120L, "2027-03-05T10:00:00Z"));
        assertEquals(HttpStatus.OK, u1Replay.getStatusCode());
        assertTrue(u1Replay.getBody().replayed());
        assertEquals(120L, usageCtrl.list(subId).get(0).units());
        assertEquals(0L, usageCtrl.getQuota(subId).overageUnits());

        InvoiceView paidView = invCtrl.pay(firstInvId);
        assertEquals("PAID", paidView.status());
        assertNotNull(paidView.paidAt());
        assertEquals("PAID", invCtrl.get(firstInvId).status());

        fx.setNow(Instant.parse("2027-04-01T00:00:00Z"));
        PeriodCloseView closed = subCtrl.closePeriod(subId);
        assertNull(closed.overageInvoice());
        assertEquals("OPEN", closed.renewalInvoice().status());
        assertEquals("VOID", invCtrl.voidInvoice(closed.renewalInvoice().id()).status());
        assertEquals(2, accountCtrl.listInvoices(accId).size());

        assertEquals("PAUSED", subCtrl.transition(subId, "pause").status());
        assertEquals("ACTIVE", subCtrl.transition(subId, "resume").status());
        assertEquals("CANCELED", subCtrl.transition(subId, "cancel").status());
        assertFalse(planCtrl.deactivate("PRO").active());
        assertEquals("SUBSCRIPTION_CREATED", auditCtrl.list("SUBSCRIPTION", subId).get(0).eventType());
    }

    @Test
    void mapsAllExceptionsToHttpStatuses() {
        ApiExceptionHandler handler = new ApiExceptionHandler();

        ResponseEntity<ErrorView> invalid = handler.handleBilling(BillingException.invalid("seats"));
        assertEquals(HttpStatus.BAD_REQUEST, invalid.getStatusCode());
        assertEquals("VALIDATION", invalid.getBody().error());
        assertEquals("seats", invalid.getBody().detail());

        ResponseEntity<ErrorView> nf = handler.handleBilling(BillingException.notFound("acc-9"));
        assertEquals(HttpStatus.NOT_FOUND, nf.getStatusCode());

        ResponseEntity<ErrorView> conflict = handler.handleBilling(BillingException.conflict("DUP", "k1"));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());

        ResponseEntity<ErrorView> unproc = handler.handleBilling(BillingException.unprocessable("RULE", "x"));
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, unproc.getStatusCode());

        ResponseEntity<ErrorView> unreadable = handler.handleUnreadable(
                new HttpMessageNotReadableException("bad json", (HttpInputMessage) null));
        assertEquals(HttpStatus.BAD_REQUEST, unreadable.getStatusCode());
        assertEquals("body", unreadable.getBody().detail());

        ResponseEntity<ErrorView> missingParam = handler.handleMissingParam(
                new MissingServletRequestParameterException("entityType", "String"));
        assertEquals(HttpStatus.BAD_REQUEST, missingParam.getStatusCode());
        assertEquals("entityType", missingParam.getBody().detail());
    }

    @Test
    void exercisesCreditAndPlanChangeControllersAndFlatJsonSerialization() {
        BillingTestFixture fx = new BillingTestFixture();
        fx.setNow(Instant.parse("2027-04-01T08:00:00Z"));
        PlanController planCtrl = new PlanController(fx.planService);
        AccountController accCtrl = new AccountController(fx.accountService, fx.invoiceService);
        SubscriptionController subCtrl = new SubscriptionController(fx.subscriptionService, fx.invoiceService);
        InvoiceController invCtrl = new InvoiceController(fx.invoiceService);
        CreditController creditCtrl = new CreditController(fx.creditService);
        PlanChangeController pcCtrl = new PlanChangeController(fx.planChangeService);

        planCtrl.create(new PlanRequest("START", "Start", "STARTER", "MONTHLY", "30.00", 500L, "0.10"));
        planCtrl.create(new PlanRequest("PRO", "Pro", "GROWTH", "MONTHLY", "60.00", 1000L, "0.05"));
        AccountView acc = accCtrl.create(new AccountRequest("org-w", "Web Org")).getBody();
        assertEquals("0.00", acc.creditBalance());

        ResponseEntity<CreditApiViews.CreditLedgerView> grant = creditCtrl.grant(
                acc.id(), new CreditApiViews.GrantCreditRequest("g-w1", "20.00", "SLA"));
        assertEquals(HttpStatus.CREATED, grant.getStatusCode());
        assertFalse(grant.getBody().replayed());
        assertEquals("20.00", grant.getBody().balanceAfter());
        assertEquals(HttpStatus.OK, creditCtrl.grant(
                acc.id(), new CreditApiViews.GrantCreditRequest("g-w1", "20.00", "SLA")).getStatusCode());
        assertEquals(1, creditCtrl.list(acc.id()).size());
        assertFalse(creditCtrl.list(acc.id()).get(0).replayed());

        SubscriptionCreatedView sub = subCtrl.create(
                new SubscriptionRequest(acc.id(), "START", 2, "2027-04-01")).getBody();
        assertEquals("20.00", sub.initialInvoice().creditApplied());
        assertEquals("40.00", sub.initialInvoice().total());
        invCtrl.pay(sub.initialInvoice().id());

        PlanChangeApiViews.PlanChangeQuoteView quote = pcCtrl.quote(
                sub.subscription().id(),
                new PlanChangeApiViews.PlanChangeQuoteRequest("PRO", 2, "2027-04-16T10:00:00Z"));
        ResponseEntity<PlanChangeApiViews.PlanChangeView> applied = pcCtrl.apply(
                sub.subscription().id(),
                new PlanChangeApiViews.PlanChangeRequest("pc-w1", "PRO", 2, "2027-04-16T10:00:00Z"));
        assertEquals(HttpStatus.CREATED, applied.getStatusCode());
        assertEquals(HttpStatus.OK, pcCtrl.apply(
                sub.subscription().id(),
                new PlanChangeApiViews.PlanChangeRequest("pc-w1", "PRO", 2, null)).getStatusCode());
        assertEquals(1, pcCtrl.list(sub.subscription().id()).size());
        assertFalse(pcCtrl.list(sub.subscription().id()).get(0).replayed());

        tools.jackson.databind.json.JsonMapper mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        tools.jackson.databind.JsonNode quoteJson = mapper.valueToTree(quote);
        assertEquals("30.00", quoteJson.get("netAmount").asString());
        assertEquals("2027-04-16", quoteJson.get("effectiveDate").asString());
        assertEquals(15L, quoteJson.get("remainingDays").asLong());
        assertEquals(15, quoteJson.size());

        tools.jackson.databind.JsonNode appliedJson = mapper.valueToTree(applied.getBody());
        assertEquals("pc-w1", appliedJson.get("idempotencyKey").asString());
        assertEquals("30.00", appliedJson.get("amountDue").asString());
        assertEquals(20, appliedJson.size());
    }
}
