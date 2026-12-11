package com.example.billing.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.billing.domain.Money;
import io.cucumber.java.ru.Дано;
import io.cucumber.java.ru.Когда;
import io.cucumber.java.ru.Тогда;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * Step definitions for mid-cycle plan/seat change quotes, proration settlement, and idempotent replay.
 */
public class PlanChangeAcceptanceSteps {

    private final AcceptanceWorld world;
    private final MutableTestClock clock;

    public PlanChangeAcceptanceSteps(AcceptanceWorld world, MutableTestClock clock) {
        this.world = world;
        this.clock = clock;
    }

    @Дано("тариф {string} деактивирован")
    public void givenPlanDeactivated(String code) throws Exception {
        world.sendPost("/api/plans/" + code + "/deactivate", "");
        assertEquals(200, world.lastStatus);
    }

    @Когда("по текущей подписке запрашивается расчёт смены на тариф {string} для {int} мест на {string}")
    public void whenQuoteWithTime(String planCode, int seats, String effectiveAt) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("targetPlanCode", planCode);
        body.put("targetSeats", seats);
        body.put("effectiveAt", effectiveAt);
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + "/plan-change/quote", body);
    }

    @Когда("по текущей подписке запрашивается расчёт смены на тариф {string} для {int} мест без поля effectiveAt")
    public void whenQuoteWithoutEffectiveAt(String planCode, int seats) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("targetPlanCode", planCode);
        body.put("targetSeats", seats);
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + "/plan-change/quote", body);
    }

    @Тогда("ответ расчёта смены тарифа имеет статус {int} тарифы {string} на {string} места {int} на {int} дату {string} и конец {string}")
    public void thenQuoteHeader(
            int status, String fromPlan, String toPlan, int fromSeats, int toSeats, String effDate, String periodEnd
    ) {
        assertEquals(status, world.lastStatus);
        assertEquals(world.lastSubscriptionId, world.lastJson.get("subscriptionId").asString());
        assertEquals(fromPlan, world.lastJson.get("fromPlanCode").asString());
        assertEquals(toPlan, world.lastJson.get("toPlanCode").asString());
        assertEquals(fromSeats, world.lastJson.get("fromSeats").asInt());
        assertEquals(toSeats, world.lastJson.get("toSeats").asInt());
        assertEquals(effDate, world.lastJson.get("effectiveDate").asString());
        assertEquals(periodEnd, world.lastJson.get("periodEnd").asString());
    }

    @Тогда("ответ расчёта смены тарифа имеет статус {int} дату {string} остаток дней {long} и итог {string}")
    public void thenQuoteSummary(int status, String effDate, long remainingDays, String netAmount) {
        assertEquals(status, world.lastStatus);
        assertEquals(effDate, world.lastJson.get("effectiveDate").asString());
        assertEquals(remainingDays, world.lastJson.get("remainingDays").asLong());
        assertEquals(netAmount, world.lastJson.get("netAmount").asString());
    }

    @Тогда("расчёт смены тарифа показывает дни {long} и {long} неиспользовано {string} начислено {string} итог {string} списание {string} зачисление {string} и к оплате {string}")
    public void thenQuoteAmounts(
            long totalDays, long remainingDays, String unused, String charge,
            String net, String applied, String added, String due
    ) {
        assertEquals(200, world.lastStatus);
        assertEquals(totalDays, world.lastJson.get("totalDays").asLong());
        assertEquals(remainingDays, world.lastJson.get("remainingDays").asLong());
        assertEquals(unused, world.lastJson.get("unusedCredit").asString());
        assertEquals(charge, world.lastJson.get("proratedCharge").asString());
        assertEquals(net, world.lastJson.get("netAmount").asString());
        assertEquals(applied, world.lastJson.get("creditApplied").asString());
        assertEquals(added, world.lastJson.get("creditAdded").asString());
        assertEquals(due, world.lastJson.get("amountDue").asString());
    }

    @Тогда("после предварительного расчёта подписка остаётся на тарифе {string} с {int} местами, история смен пуста, счётов остаётся {int}, а баланс клиента {string} равен {string}")
    public void thenQuoteLeftDatabaseUnchanged(
            String planCode, int seats, int invoiceCount, String extRef, String balance
    ) throws Exception {
        JsonNode sub = world.fetchJson("/api/subscriptions/" + world.lastSubscriptionId);
        assertEquals(planCode, sub.get("planCode").asString());
        assertEquals(seats, sub.get("seats").asInt());
        assertEquals(0, world.fetchJson("/api/subscriptions/" + world.lastSubscriptionId + "/plan-changes").size());
        String accId = world.accountId(extRef);
        assertEquals(invoiceCount, world.fetchJson("/api/accounts/" + accId + "/invoices").size());
        assertEquals(balance, world.fetchJson("/api/accounts/" + accId).get("creditBalance").asString());
    }

    @Когда("по текущей подписке применяется смена тарифа с ключом {string} на тариф {string} для {int} мест на {string}")
    public void whenApplyPlanChange(String key, String planCode, int seats, String effectiveAt) throws Exception {
        sendApply(key, planCode, seats, effectiveAt, true);
    }

    @Дано("по текущей подписке применена смена тарифа с ключом {string} на тариф {string} для {int} мест на {string}")
    public void givenAppliedPlanChange(String key, String planCode, int seats, String effectiveAt) throws Exception {
        sendApply(key, planCode, seats, effectiveAt, true);
        assertEquals(201, world.lastStatus);
    }

    @Когда("по текущей подписке применяется смена тарифа с ключом {string} на тариф {string} для {int} мест с null в поле effectiveAt")
    public void whenApplyPlanChangeNullEffectiveAt(String key, String planCode, int seats) throws Exception {
        sendApply(key, planCode, seats, null, true);
    }

    @Тогда("ответ применения смены тарифа имеет статус {int} повтор {word} время применения {string} итог {string} списание {string} зачисление {string} и к оплате {string}")
    public void thenApplyResponseUpgrade(
            int status, String replayedRaw, String appliedAt, String net, String applied, String added, String due
    ) {
        assertEquals(status, world.lastStatus);
        assertEquals(Boolean.parseBoolean(replayedRaw), world.lastJson.get("replayed").asBoolean());
        assertEquals(appliedAt, world.lastJson.get("appliedAt").asString());
        assertEquals(net, world.lastJson.get("netAmount").asString());
        assertEquals(applied, world.lastJson.get("creditApplied").asString());
        assertEquals(added, world.lastJson.get("creditAdded").asString());
        assertEquals(due, world.lastJson.get("amountDue").asString());
        assertFalse(world.lastJson.get("prorationInvoiceId").isNull());
    }

    @Тогда("выпущенный счёт PRORATION на период с {string} по {string} имеет время выпуска {string} статус {string} признак оплаты {word} подытог {string} списание {string} итог {string} и строки пропорции из {string} {string} {string} в {string} {string} {string} за {long} дней")
    public void thenProrationInvoiceDetails(
            String start, String end, String issuedAt, String status, String paidRaw,
            String subtotal, String creditApplied, String total,
            String fromPlan, String fromPrice, String creditAmt,
            String toPlan, String toPrice, String chargeAmt, long days
    ) throws Exception {
        JsonNode inv = world.fetchJson("/api/invoices/" + world.lastProrationInvoiceId);
        assertEquals("PRORATION", inv.get("kind").asString());
        assertEquals(start, inv.get("periodStart").asString());
        assertEquals(end, inv.get("periodEnd").asString());
        assertEquals(issuedAt, inv.get("issuedAt").asString());
        assertEquals(status, inv.get("status").asString());
        boolean paid = Boolean.parseBoolean(paidRaw);
        assertEquals(paid, !inv.get("paidAt").isNull());
        if (paid) {
            assertEquals(issuedAt, inv.get("paidAt").asString());
        }
        assertEquals(subtotal, inv.get("subtotal").asString());
        assertEquals(creditApplied, inv.get("creditApplied").asString());
        assertEquals(total, inv.get("total").asString());
        JsonNode lines = inv.get("lines");
        assertEquals(2, lines.size());
        assertLine(lines.get(0), "PRORATION_CREDIT", "Unused time on plan " + fromPlan, days, fromPrice, creditAmt);
        assertLine(lines.get(1), "PRORATION_CHARGE", "Remaining time on plan " + toPlan, days, toPrice, chargeAmt);
    }

    @Тогда("организация {string} имеет кредитный баланс {string} и запись зачёта счёта PRORATION в журнале кредитов и аудите")
    public void thenProrationCreditLedgerAndAudit(String extRef, String balance) throws Exception {
        String id = world.accountId(extRef);
        assertEquals(balance, world.fetchJson("/api/accounts/" + id).get("creditBalance").asString());
        JsonNode ledger = world.fetchJson("/api/accounts/" + id + "/credits");
        JsonNode last = ledger.get(ledger.size() - 1);
        assertEquals("INVOICE_APPLIED", last.get("type").asString());
        assertEquals(world.lastProrationInvoiceId, last.get("referenceId").asString());
        assertEquals("Applied to invoice " + world.lastProrationInvoiceId, last.get("reason").asString());
        assertAuditContains("ACCOUNT", id, "CREDITS_APPLIED", null);
    }

    @Тогда("текущая подписка переведена на тариф {string} с {int} местами и периодом с {string} по {string}, история смен содержит {int} запись с повтором {word}, а аудит содержит события смены подписки и выпуска счёта PRORATION")
    public void thenSubscriptionUpdatedAndAudited(
            String planCode, int seats, String start, String end, int historySize, String replayedRaw
    ) throws Exception {
        JsonNode sub = world.fetchJson("/api/subscriptions/" + world.lastSubscriptionId);
        assertEquals(planCode, sub.get("planCode").asString());
        assertEquals(seats, sub.get("seats").asInt());
        assertEquals(start, sub.get("periodStart").asString());
        assertEquals(end, sub.get("periodEnd").asString());
        JsonNode history = world.fetchJson("/api/subscriptions/" + world.lastSubscriptionId + "/plan-changes");
        assertEquals(historySize, history.size());
        assertEquals(Boolean.parseBoolean(replayedRaw), history.get(0).get("replayed").asBoolean());
        assertAuditContains("SUBSCRIPTION", world.lastSubscriptionId, "SUBSCRIPTION_PLAN_CHANGED", null);
        assertAuditContains("INVOICE", world.lastProrationInvoiceId, "INVOICE_ISSUED", "kind=PRORATION,");
    }

    @Когда("текущее время сервиса устанавливается на {string} и по текущей подписке закрывается расчётный период")
    public void whenSetClockAndClosePeriod(String isoInstant) throws Exception {
        clock.set(Instant.parse(isoInstant));
        world.sendPost("/api/subscriptions/" + world.lastSubscriptionId + "/close-period", "");
        assertEquals(200, world.lastStatus);
    }

    @Тогда("ответ применения смены тарифа имеет статус {int} без счёта PRORATION с целевым тарифом {string} местами {int} неиспользовано {string} начислено {string} итог {string} зачисление {string} и повтор {word}")
    public void thenApplyNoInvoice(
            int status, String toPlan, int toSeats, String unused, String charge,
            String net, String added, String replayedRaw
    ) {
        assertEquals(status, world.lastStatus);
        assertTrue(world.lastJson.get("prorationInvoiceId").isNull());
        assertEquals(toPlan, world.lastJson.get("toPlanCode").asString());
        assertEquals(toSeats, world.lastJson.get("toSeats").asInt());
        assertEquals(unused, world.lastJson.get("unusedCredit").asString());
        assertEquals(charge, world.lastJson.get("proratedCharge").asString());
        assertEquals(net, world.lastJson.get("netAmount").asString());
        assertEquals(added, world.lastJson.get("creditAdded").asString());
        assertEquals("0.00", world.lastJson.get("creditApplied").asString());
        assertEquals("0.00", world.lastJson.get("amountDue").asString());
        assertEquals(Boolean.parseBoolean(replayedRaw), world.lastJson.get("replayed").asBoolean());
    }

    @Тогда("организация {string} имеет кредитный баланс {string} и {int} записей в журнале кредитов с записью возврата смены тарифа при {string}")
    public void thenDowngradeCreditLedgerAndAudit(String extRef, String balance, int count, String added) throws Exception {
        String id = world.accountId(extRef);
        assertEquals(balance, world.fetchJson("/api/accounts/" + id).get("creditBalance").asString());
        JsonNode ledger = world.fetchJson("/api/accounts/" + id + "/credits");
        assertEquals(count, ledger.size());
        if (Money.parse(added).isPositive()) {
            JsonNode last = ledger.get(ledger.size() - 1);
            assertEquals("PLAN_CHANGE_CREDIT", last.get("type").asString());
            assertEquals(added, last.get("amount").asString());
            assertEquals(world.lastPlanChangeId, last.get("referenceId").asString());
            assertEquals("Proration credit for subscription " + world.lastSubscriptionId, last.get("reason").asString());
            assertAuditContains("ACCOUNT", id, "CREDITS_EARNED", null);
        }
    }

    @Тогда("текущая квота подписки показывает использовано {long} лимит {long} и остаток {long}")
    public void thenQuotaUsedIncludedRemaining(long used, long included, long remaining) throws Exception {
        JsonNode quota = world.fetchJson("/api/subscriptions/" + world.lastSubscriptionId + "/quota");
        assertEquals(used, quota.get("usedUnits").asLong());
        assertEquals(included, quota.get("includedUnits").asLong());
        assertEquals(remaining, quota.get("remainingUnits").asLong());
    }

    @Тогда("ответ применения смены тарифа имеет статус {int} дату {string} остаток дней {long} итог {string} и наличие счёта PRORATION {word}")
    public void thenApplyDateDeltaInvoiceFlag(
            int status, String effDate, long remainingDays, String net, String hasInvoiceRaw
    ) {
        assertEquals(status, world.lastStatus);
        assertEquals(effDate, world.lastJson.get("effectiveDate").asString());
        assertEquals(remainingDays, world.lastJson.get("remainingDays").asLong());
        assertEquals(net, world.lastJson.get("netAmount").asString());
        assertEquals(Boolean.parseBoolean(hasInvoiceRaw), !world.lastJson.get("prorationInvoiceId").isNull());
    }

    @Когда("при открытом счёте PRORATION он оплачивается и по текущей подписке применяется смена тарифа с ключом {string} на тариф {string} для {int} мест на {string}")
    public void whenPayProrationIfOpenAndApplyNext(String key, String planCode, int seats, String effAt) throws Exception {
        if (world.lastProrationInvoiceId != null) {
            JsonNode inv = world.fetchJson("/api/invoices/" + world.lastProrationInvoiceId);
            if ("OPEN".equals(inv.get("status").asString())) {
                world.sendPost("/api/invoices/" + world.lastProrationInvoiceId + "/pay", "");
                assertEquals(200, world.lastStatus);
            }
        }
        sendApply(key, planCode, seats, effAt, true);
        assertEquals(201, world.lastStatus);
    }

    @Тогда("история смен текущей подписки содержит {int} запись/записи/записей с ключами {string} в порядке применения и флагом повтора {word}")
    public void thenPlanChangeHistory(int count, String keysCsv, String replayedRaw) throws Exception {
        JsonNode list = world.fetchJson("/api/subscriptions/" + world.lastSubscriptionId + "/plan-changes");
        assertEquals(count, list.size());
        String[] keys = keysCsv.split(",");
        boolean expectedReplay = Boolean.parseBoolean(replayedRaw);
        for (int i = 0; i < keys.length; i++) {
            assertEquals(keys[i], list.get(i).get("idempotencyKey").asString());
            assertEquals(expectedReplay, list.get(i).get("replayed").asBoolean());
        }
    }

    @Дано("текущее время сервиса смещено на следующий день после {string}")
    public void givenClockNextDay(String dateStr) {
        clock.set(Instant.parse(LocalDate.parse(dateStr).plusDays(1) + "T10:00:00Z"));
    }

    @Дано("текущая подписка приостановлена, а клиент {string} приостановлен")
    public void givenSubAndAccountSuspended(String extRef) throws Exception {
        world.sendPost("/api/subscriptions/" + world.lastSubscriptionId + "/pause", "");
        assertEquals(200, world.lastStatus);
        world.sendPost("/api/accounts/" + world.accountId(extRef) + "/suspend", "");
        assertEquals(200, world.lastStatus);
    }

    @Когда("по текущей подписке повторяется смена тарифа с ключом {string} на тариф {string} в нижнем регистре для {int} мест на {string}")
    public void whenReplayLowercasePlan(String key, String planCode, int seats, String effAt) throws Exception {
        sendApply(key, planCode.toLowerCase(Locale.ROOT), seats, effAt, true);
    }

    @Когда("по текущей подписке повторяется смена тарифа с ключом {string} на тариф {string} для {int} мест без поля effectiveAt")
    public void whenReplayWithoutEffectiveAt(String key, String planCode, int seats) throws Exception {
        sendApply(key, planCode, seats, null, false);
    }

    @Когда("по текущей подписке повторяется смена тарифа с ключом {string} на тариф {string} для {int} мест с null в поле effectiveAt")
    public void whenReplayNullEffectiveAt(String key, String planCode, int seats) throws Exception {
        sendApply(key, planCode, seats, null, true);
    }

    @Когда("по текущей подписке повторяется смена тарифа с ключом {string} на тариф {string} для числа мест на 1 больше {int} на {string}")
    public void whenReplayMoreSeats(String key, String planCode, int seats, String effAt) throws Exception {
        sendApply(key, planCode, seats + 1, effAt, true);
    }

    @Когда("по текущей подписке повторяется смена тарифа с ключом {string} на тариф {string} для {int} мест на следующий день после {string}")
    public void whenReplayNextDay(String key, String planCode, int seats, String dateStr) throws Exception {
        sendApply(key, planCode, seats, LocalDate.parse(dateStr).plusDays(1) + "T10:00:00Z", true);
    }

    @Тогда("повтор смены тарифа возвращает статус {int} сохранённый идентификатор дату {string} итог {string} и повтор {word}")
    public void thenReplayMatches(int status, String effDate, String netAmount, String replayedRaw) {
        assertEquals(status, world.lastStatus);
        assertEquals(world.lastPlanChangeId, world.lastJson.get("id").asString());
        assertEquals(effDate, world.lastJson.get("effectiveDate").asString());
        assertEquals(netAmount, world.lastJson.get("netAmount").asString());
        assertEquals(Boolean.parseBoolean(replayedRaw), world.lastJson.get("replayed").asBoolean());
    }

    private void sendApply(String key, String planCode, int seats, String effectiveAt, boolean includeEff) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("idempotencyKey", key);
        body.put("targetPlanCode", planCode);
        body.put("targetSeats", seats);
        if (includeEff) {
            body.put("effectiveAt", effectiveAt);
        }
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + "/plan-change", body);
        if (world.lastStatus == 201) {
            world.lastPlanChangeId = world.lastJson.get("id").asString();
            world.lastProrationInvoiceId = world.lastJson.get("prorationInvoiceId").isNull()
                    ? null : world.lastJson.get("prorationInvoiceId").asString();
        }
    }

    private void assertAuditContains(String entityType, String entityId, String eventType, String payloadPrefix) throws Exception {
        JsonNode events = world.fetchJson("/api/audit-events?entityType=" + entityType + "&entityId=" + entityId);
        boolean found = false;
        for (JsonNode ev : events) {
            boolean matchesType = eventType.equals(ev.get("eventType").asString());
            boolean matchesPayload = payloadPrefix == null || ev.get("payload").asString().startsWith(payloadPrefix);
            if (matchesType && matchesPayload) {
                found = true;
            }
        }
        assertTrue(found);
    }

    private static void assertLine(JsonNode line, String type, String desc, long qty, String unitPrice, String amount) {
        assertEquals(type, line.get("type").asString());
        assertEquals(desc, line.get("description").asString());
        assertEquals(qty, line.get("quantity").asLong());
        assertEquals(unitPrice, line.get("unitPrice").asString());
        assertEquals(amount, line.get("amount").asString());
    }
}
