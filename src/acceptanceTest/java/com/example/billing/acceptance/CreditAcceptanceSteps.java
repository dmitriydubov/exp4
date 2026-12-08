package com.example.billing.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.billing.domain.Money;
import io.cucumber.java.ru.Дано;
import io.cucumber.java.ru.Когда;
import io.cucumber.java.ru.Тогда;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * Step definitions for organization credit balances, grants, ledger history, and invoice credit settlement.
 */
public class CreditAcceptanceSteps {

    private final AcceptanceWorld world;

    public CreditAcceptanceSteps(AcceptanceWorld world) {
        this.world = world;
    }

    @Тогда("организация {string} имеет кредитный баланс {string} и пустой журнал кредитов")
    public void thenAccountBalanceAndEmptyLedger(String extRef, String expectedBalance) throws Exception {
        String id = world.accountId(extRef);
        assertEquals(expectedBalance, world.fetchJson("/api/accounts/" + id).get("creditBalance").asString());
        assertEquals(0, world.fetchJson("/api/accounts/" + id + "/credits").size());
    }

    @Когда("клиенту {string} начисляется кредит на сумму {string} с ключом {string} и причиной {string}")
    public void whenGrantCredit(String extRef, String amount, String key, String reason) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("idempotencyKey", key);
        body.put("amount", amount);
        body.put("reason", reason);
        world.lastGrantKey = key;
        world.sendPostJson("/api/accounts/" + world.accountId(extRef) + "/credits", body);
        if (world.lastStatus == 201) {
            world.grantIds.putIfAbsent(key, world.lastJson.get("id").asString());
        }
    }

    @Дано("клиенту {string} начислен кредит на сумму {string} с ключом {string} и причиной {string}")
    public void givenGrantedCredit(String extRef, String amount, String key, String reason) throws Exception {
        whenGrantCredit(extRef, amount, key, reason);
        assertEquals(201, world.lastStatus);
    }

    @Дано("клиенту {string} подготовлен кредитный баланс {string} с ключом {string} и причиной {string}")
    public void givenPreparedCredit(String extRef, String amount, String key, String reason) throws Exception {
        if (Money.parse(amount).isPositive()) {
            givenGrantedCredit(extRef, amount, key, reason);
        }
    }

    @Дано("клиент {string} приостановлен")
    public void givenSuspendedAccount(String extRef) throws Exception {
        world.sendPost("/api/accounts/" + world.accountId(extRef) + "/suspend", "");
        assertEquals(200, world.lastStatus);
    }

    @Тогда("ответ начисления кредита имеет статус {int} тип {string} сумму {string} баланс {string} причину {string} без ссылки и повтор {word}")
    public void thenGrantResponse(
            int status, String type, String amount, String balance, String reason, String replayedRaw
    ) {
        assertEquals(status, world.lastStatus);
        assertEquals(type, world.lastJson.get("type").asString());
        assertEquals(amount, world.lastJson.get("amount").asString());
        assertEquals(balance, world.lastJson.get("balanceAfter").asString());
        assertEquals(reason, world.lastJson.get("reason").asString());
        assertTrue(world.lastJson.get("referenceId").isNull());
        assertEquals(Boolean.parseBoolean(replayedRaw), world.lastJson.get("replayed").asBoolean());
    }

    @Тогда("ответ повтора начисления кредита имеет статус {int} сохранённый идентификатор баланс {string} и повтор {word}")
    public void thenGrantReplayResponse(int status, String expectedBalance, String replayedRaw) {
        assertEquals(status, world.lastStatus);
        assertEquals(world.grantIds.get(world.lastGrantKey), world.lastJson.get("id").asString());
        assertEquals(expectedBalance, world.lastJson.get("balanceAfter").asString());
        assertEquals(Boolean.parseBoolean(replayedRaw), world.lastJson.get("replayed").asBoolean());
    }

    @Тогда("организация {string} при чтении, приостановке и повторной активации сохраняет кредитный баланс {string}")
    public void thenAccountKeepsBalanceAcrossTransitions(String extRef, String expectedBalance) throws Exception {
        String id = world.accountId(extRef);
        assertEquals(expectedBalance, world.fetchJson("/api/accounts/" + id).get("creditBalance").asString());
        world.sendPost("/api/accounts/" + id + "/suspend", "");
        assertEquals(200, world.lastStatus);
        assertEquals(expectedBalance, world.lastJson.get("creditBalance").asString());
        world.sendPost("/api/accounts/" + id + "/activate", "");
        assertEquals(200, world.lastStatus);
        assertEquals(expectedBalance, world.lastJson.get("creditBalance").asString());
    }

    @Тогда("журнал кредитов клиента {string} содержит {int} записи с типами {string} в порядке совершения и флагом повтора {word}")
    public void thenCreditLedgerTypes(String extRef, int count, String typesCsv, String replayedRaw) throws Exception {
        JsonNode entries = world.fetchJson("/api/accounts/" + world.accountId(extRef) + "/credits");
        assertEquals(count, entries.size());
        String[] expected = typesCsv.split(",");
        boolean expectedReplay = Boolean.parseBoolean(replayedRaw);
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], entries.get(i).get("type").asString());
            assertEquals(expectedReplay, entries.get(i).get("replayed").asBoolean());
        }
    }

    @Тогда("аудит организации {string} содержит {int} события/событий {string}")
    public void thenAccountAuditCount(String extRef, int expectedCount, String eventType) throws Exception {
        JsonNode events = world.fetchJson("/api/audit-events?entityType=ACCOUNT&entityId=" + world.accountId(extRef));
        long actual = 0L;
        for (JsonNode ev : events) {
            if (eventType.equals(ev.get("eventType").asString())) {
                actual++;
            }
        }
        assertEquals(expectedCount, actual);
    }

    @Тогда("организация {string} имеет кредитный баланс {string} и {int} запись/записи/записей в журнале кредитов")
    public void thenAccountBalanceAndLedgerCount(String extRef, String expectedBalance, int count) throws Exception {
        String id = world.accountId(extRef);
        assertEquals(expectedBalance, world.fetchJson("/api/accounts/" + id).get("creditBalance").asString());
        assertEquals(count, world.fetchJson("/api/accounts/" + id + "/credits").size());
    }

    @Когда("клиенту {string} повторяется начисление кредита с ключом {string} суммой на 1.00 больше {string} и причиной {string}")
    public void whenReplayCreditHigherAmount(String extRef, String key, String baseAmount, String reason) throws Exception {
        String higher = Money.parse(baseAmount).add(Money.parse("1.00")).toString();
        whenGrantCredit(extRef, higher, key, reason);
    }

    @Когда("для несуществующего клиента {string} отправляется запрос начисления кредита без поля {string}")
    public void whenGrantMissingFieldMissingAccount(String missingId, String omittedField) throws Exception {
        Map<String, Object> body = validGrantBody();
        body.remove(omittedField);
        world.sendPostJson("/api/accounts/" + missingId + "/credits", body);
    }

    @Когда("для клиента {string} отправляется запрос начисления кредита без поля {string}")
    public void whenGrantMissingField(String extRef, String omittedField) throws Exception {
        Map<String, Object> body = validGrantBody();
        body.remove(omittedField);
        world.sendPostJson("/api/accounts/" + world.accountId(extRef) + "/credits", body);
    }

    @Когда("для клиента {string} отправляется запрос начисления кредита без полей {string} и {string}")
    public void whenGrantMissingTwoFields(String extRef, String f1, String f2) throws Exception {
        Map<String, Object> body = validGrantBody();
        body.remove(f1);
        body.remove(f2);
        world.sendPostJson("/api/accounts/" + world.accountId(extRef) + "/credits", body);
    }

    @Когда("для клиента {string} отправляется запрос начисления кредита с null в поле {string}")
    public void whenGrantNullField(String extRef, String field) throws Exception {
        Map<String, Object> body = validGrantBody();
        body.put(field, null);
        world.sendPostJson("/api/accounts/" + world.accountId(extRef) + "/credits", body);
    }

    @Когда("для клиента {string} отправляется запрос начисления кредита с пустой строкой в поле {string}")
    public void whenGrantEmptyField(String extRef, String field) throws Exception {
        Map<String, Object> body = validGrantBody();
        body.put(field, "");
        world.sendPostJson("/api/accounts/" + world.accountId(extRef) + "/credits", body);
    }

    @Когда("для клиента {string} отправляется запрос начисления кредита с массивом [] в поле {string}")
    public void whenGrantArrayField(String extRef, String field) throws Exception {
        Map<String, Object> body = validGrantBody();
        body.put(field, List.of());
        world.sendPostJson("/api/accounts/" + world.accountId(extRef) + "/credits", body);
    }

    @Когда("для клиента {string} отправляется запрос начисления кредита с синтаксически битым JSON {string}")
    public void whenGrantBrokenJson(String extRef, String brokenJson) throws Exception {
        world.sendPost("/api/accounts/" + world.accountId(extRef) + "/credits", brokenJson);
    }

    @Когда("для клиента {string} отправляется запрос начисления кредита с граничным значением поля {string} на пределе {int}")
    public void whenGrantAtBoundary(String extRef, String field, int limit) throws Exception {
        sendGrantWithBoundaryValue(extRef, field, limit);
    }

    @Когда("для клиента {string} отправляется запрос начисления кредита с превышением поля {string} на 1 выше {int}")
    public void whenGrantAboveBoundary(String extRef, String field, int limit) throws Exception {
        sendGrantWithBoundaryValue(extRef, field, limit + 1);
    }

    @Когда("для клиента {string} отправляется запрос начисления кредита с полем {string} равным {string}")
    public void whenGrantFieldValue(String extRef, String field, String value) throws Exception {
        Map<String, Object> body = validGrantBody();
        body.put(field, value);
        world.sendPostJson("/api/accounts/" + world.accountId(extRef) + "/credits", body);
    }

    @Когда("выполняется HTTP-запрос {string} к маршруту кредитов {string} с валидным телом начисления")
    public void whenCreditHttpRequest(String method, String path) throws Exception {
        String body = "GET".equals(method) ? null : AcceptanceWorld.JSON.writeValueAsString(validGrantBody());
        world.send(method, path, body);
    }

    @Тогда("стартовый счёт подписки имеет подытог {string} списание кредита {string} итог {string} статус {string} и признак оплаты {word}")
    public void thenInitialInvoiceSettlement(
            String subtotal, String creditApplied, String total, String status, String paidRaw
    ) {
        JsonNode inv = world.lastJson.get("initialInvoice");
        assertEquals(subtotal, inv.get("subtotal").asString());
        assertEquals(creditApplied, inv.get("creditApplied").asString());
        assertEquals(total, inv.get("total").asString());
        assertEquals(status, inv.get("status").asString());
        boolean paid = Boolean.parseBoolean(paidRaw);
        assertEquals(paid, !inv.get("paidAt").isNull());
        if (paid) {
            assertEquals(inv.get("issuedAt").asString(), inv.get("paidAt").asString());
        }
    }

    @Тогда("чтение стартового счёта отдельно и в списке счетов клиента {string} возвращает списание кредита {string} итог {string} и статус {string}")
    public void thenInitialInvoiceReadableEverywhere(
            String extRef, String creditApplied, String total, String status
    ) throws Exception {
        JsonNode single = world.fetchJson("/api/invoices/" + world.initialInvoiceId);
        assertEquals(creditApplied, single.get("creditApplied").asString());
        assertEquals(total, single.get("total").asString());
        assertEquals(status, single.get("status").asString());

        JsonNode list = world.fetchJson("/api/accounts/" + world.accountId(extRef) + "/invoices");
        JsonNode found = null;
        for (JsonNode item : list) {
            if (world.initialInvoiceId.equals(item.get("id").asString())) {
                found = item;
            }
        }
        assertTrue(found != null);
        assertEquals(creditApplied, found.get("creditApplied").asString());
        assertEquals(total, found.get("total").asString());
        assertEquals(status, found.get("status").asString());
    }

    @Тогда("организация {string} имеет кредитный баланс {string} и {int} записей в журнале кредитов с записью зачёта стартового счёта при {string}")
    public void thenAccountAfterInitialSettlement(String extRef, String balance, int count, String applied) throws Exception {
        String id = world.accountId(extRef);
        assertEquals(balance, world.fetchJson("/api/accounts/" + id).get("creditBalance").asString());
        JsonNode ledger = world.fetchJson("/api/accounts/" + id + "/credits");
        assertEquals(count, ledger.size());
        if (Money.parse(applied).isPositive()) {
            JsonNode last = ledger.get(ledger.size() - 1);
            assertEquals("INVOICE_APPLIED", last.get("type").asString());
            assertEquals(applied, last.get("amount").asString());
            assertEquals(world.initialInvoiceId, last.get("referenceId").asString());
            assertEquals("Applied to invoice " + world.initialInvoiceId, last.get("reason").asString());
            assertFalse(last.get("replayed").asBoolean());
            thenAccountAuditCount(extRef, 1, "CREDITS_APPLIED");
        } else {
            thenAccountAuditCount(extRef, 0, "CREDITS_APPLIED");
        }
    }

    @Дано("стартовый счёт текущей подписки оплачен")
    public void givenInitialInvoicePaid() throws Exception {
        world.sendPost("/api/invoices/" + world.initialInvoiceId + "/pay", "");
        assertEquals(200, world.lastStatus);
    }

    @Дано("к стартовому счёту применено действие {string}")
    public void givenInitialInvoiceAction(String actionPath) throws Exception {
        world.sendPost("/api/invoices/" + world.initialInvoiceId + actionPath, "");
        assertEquals(200, world.lastStatus);
    }

    @Когда("по текущей подписке закрывается расчётный период")
    public void whenClosePeriod() throws Exception {
        world.sendPost("/api/subscriptions/" + world.lastSubscriptionId + "/close-period", "");
        assertEquals(200, world.lastStatus);
        world.lastOverageInvoiceId = world.lastJson.get("overageInvoice").isNull()
                ? null : world.lastJson.get("overageInvoice").get("id").asString();
        world.lastRenewalInvoiceId = world.lastJson.get("renewalInvoice").get("id").asString();
    }

    @Тогда("счёт перерасхода имеет подытог {string} списание кредита {string} итог {string} и статус {string}")
    public void thenOverageInvoice(String subtotal, String creditApplied, String total, String status) {
        assertInvoiceFields(world.lastJson.get("overageInvoice"), subtotal, creditApplied, total, status);
    }

    @Тогда("счёт продления имеет подытог {string} списание кредита {string} итог {string} и статус {string}")
    public void thenRenewalInvoice(String subtotal, String creditApplied, String total, String status) {
        assertInvoiceFields(world.lastJson.get("renewalInvoice"), subtotal, creditApplied, total, status);
    }

    @Тогда("счёт продления имеет подытог {string}")
    public void thenRenewalSubtotal(String subtotal) {
        assertEquals(subtotal, world.lastJson.get("renewalInvoice").get("subtotal").asString());
    }

    @Тогда("организация {string} имеет кредитный баланс {string} и {int} записей в журнале кредитов в порядке перерасход затем продление")
    public void thenLedgerOrderOverageThenRenewal(String extRef, String balance, int count) throws Exception {
        String id = world.accountId(extRef);
        assertEquals(balance, world.fetchJson("/api/accounts/" + id).get("creditBalance").asString());
        JsonNode ledger = world.fetchJson("/api/accounts/" + id + "/credits");
        assertEquals(count, ledger.size());
        assertEquals("INVOICE_APPLIED", ledger.get(1).get("type").asString());
        assertEquals(world.lastOverageInvoiceId, ledger.get(1).get("referenceId").asString());
        assertFalse(ledger.get(1).get("replayed").asBoolean());
        if (count >= 3) {
            assertEquals("INVOICE_APPLIED", ledger.get(2).get("type").asString());
            assertEquals(world.lastRenewalInvoiceId, ledger.get(2).get("referenceId").asString());
            assertFalse(ledger.get(2).get("replayed").asBoolean());
        }
    }

    @Когда("стартовый счёт текущей подписки аннулируется")
    public void whenVoidInitialInvoice() throws Exception {
        world.sendPost("/api/invoices/" + world.initialInvoiceId + "/void", "");
    }

    @Тогда("ответ аннулирования счёта имеет статус {int} состояние {string} и списание кредита {string}")
    public void thenVoidResponse(int status, String state, String creditApplied) {
        assertEquals(status, world.lastStatus);
        assertEquals(state, world.lastJson.get("status").asString());
        assertEquals(creditApplied, world.lastJson.get("creditApplied").asString());
    }

    @Тогда("организация {string} имеет кредитный баланс {string} и {int} записей в журнале кредитов с записью возврата при {string}")
    public void thenAccountAfterVoidRestore(String extRef, String balance, int count, String restored) throws Exception {
        String id = world.accountId(extRef);
        assertEquals(balance, world.fetchJson("/api/accounts/" + id).get("creditBalance").asString());
        JsonNode ledger = world.fetchJson("/api/accounts/" + id + "/credits");
        assertEquals(count, ledger.size());
        if (Money.parse(restored).isPositive()) {
            JsonNode last = ledger.get(ledger.size() - 1);
            assertEquals("INVOICE_VOID_RESTORED", last.get("type").asString());
            assertEquals(restored, last.get("amount").asString());
            assertEquals(world.initialInvoiceId, last.get("referenceId").asString());
            assertEquals("Restored from voided invoice " + world.initialInvoiceId, last.get("reason").asString());
            assertFalse(last.get("replayed").asBoolean());
        }
    }

    private void sendGrantWithBoundaryValue(String extRef, String field, int limit) throws Exception {
        Map<String, Object> body = validGrantBody();
        if ("amount".equals(field)) {
            body.put(field, "1." + "1".repeat(Math.max(1, limit)));
        } else if ("reason".equals(field)) {
            body.put(field, limit <= 1 ? "\uD83D\uDE00" : "\uD83D\uDE00" + "a".repeat(limit - 1));
        } else {
            body.put(field, "k".repeat(Math.max(1, limit)));
        }
        world.sendPostJson("/api/accounts/" + world.accountId(extRef) + "/credits", body);
    }

    private Map<String, Object> validGrantBody() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("idempotencyKey", world.nextKey("gk"));
        body.put("amount", "10.00");
        body.put("reason", "Valid credit");
        return body;
    }

    private static void assertInvoiceFields(JsonNode inv, String subtotal, String creditApplied, String total, String status) {
        assertEquals(subtotal, inv.get("subtotal").asString());
        assertEquals(creditApplied, inv.get("creditApplied").asString());
        assertEquals(total, inv.get("total").asString());
        assertEquals(status, inv.get("status").asString());
    }
}
