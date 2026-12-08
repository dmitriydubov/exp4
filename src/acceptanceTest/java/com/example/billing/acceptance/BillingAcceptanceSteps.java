package com.example.billing.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.cucumber.java.ru.Дано;
import io.cucumber.java.ru.Когда;
import io.cucumber.java.ru.Тогда;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Step definitions exercising subscription creation, usage quotas, and invoice calculation over HTTP.
 */
public class BillingAcceptanceSteps {

    private final AcceptanceWorld world;
    private final MutableTestClock clock;

    public BillingAcceptanceSteps(AcceptanceWorld world, MutableTestClock clock) {
        this.world = world;
        this.clock = clock;
    }

    @Дано("текущее время сервиса {string}")
    public void givenClock(String isoInstant) {
        clock.set(Instant.parse(isoInstant));
    }

    @Дано("зарегистрирован тариф {string} с циклом {string} ценой {string} квотой {long} и тарифом перерасхода {string}")
    public void givenPlan(String code, String cycle, String basePrice, long includedUnits, String overagePrice) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("name", "Plan " + code);
        body.put("tier", "GROWTH");
        body.put("cycle", cycle);
        body.put("basePrice", basePrice);
        body.put("includedUnits", includedUnits);
        body.put("overageUnitPrice", overagePrice);
        world.sendPostJson("/api/plans", body);
        assertEquals(201, world.lastStatus);
    }

    @Дано("зарегистрирован клиент с внешним кодом {string}")
    public void givenAccount(String externalRef) throws Exception {
        world.sendPostJson("/api/accounts", Map.of("externalRef", externalRef, "name", "Org " + externalRef));
        assertEquals(201, world.lastStatus);
        world.accountIds.put(externalRef, world.lastJson.get("id").asString());
    }

    @Когда("клиент {string} оформляет подписку на тариф {string} на {int} мест с даты {string}")
    public void whenCreateSubscription(String externalRef, String planCode, int seats, String startDate) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("accountId", world.accountId(externalRef));
        body.put("planCode", planCode);
        body.put("seats", seats);
        body.put("startDate", startDate);
        world.sendPostJson("/api/subscriptions", body);
        if (world.lastStatus == 201) {
            world.lastSubscriptionId = world.lastJson.get("subscription").get("id").asString();
            world.initialInvoiceId = world.lastJson.get("initialInvoice").get("id").asString();
        }
    }

    @Когда("по текущей подписке поступает потребление {long} единиц с ключом {string} и временем {string}")
    public void whenRecordUsage(long units, String idempotencyKey, String recordedAt) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("idempotencyKey", idempotencyKey);
        body.put("metric", "API_CALLS");
        body.put("units", units);
        body.put("recordedAt", recordedAt);
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + "/usage", body);
        assertEquals(201, world.lastStatus);
    }

    @Тогда("ответ создания подписки имеет код {int} период до {string} и стартовый счёт на сумму {string}")
    public void thenSubscriptionCreated(int expectedStatus, String expectedPeriodEnd, String expectedInvoiceTotal) {
        assertEquals(expectedStatus, world.lastStatus);
        assertEquals(expectedPeriodEnd, world.lastJson.get("subscription").get("periodEnd").asString());
        assertEquals(expectedInvoiceTotal, world.lastJson.get("initialInvoice").get("total").asString());
    }

    @Тогда("текущая квота подписки показывает лимит {long} перерасход {long} и оценку {string}")
    public void thenQuotaMatches(long expectedIncluded, long expectedOverage, String expectedAmount) throws Exception {
        world.sendGet("/api/subscriptions/" + world.lastSubscriptionId + "/quota");
        assertEquals(200, world.lastStatus);
        assertEquals(expectedIncluded, world.lastJson.get("includedUnits").asLong());
        assertEquals(expectedOverage, world.lastJson.get("overageUnits").asLong());
        assertEquals(expectedAmount, world.lastJson.get("estimatedOverage").asString());
    }

    @Тогда("последний ответ имеет статус {int}")
    public void thenLastStatus(int expectedStatus) {
        assertEquals(expectedStatus, world.lastStatus);
    }

    @Тогда("последний ответ имеет статус {int} ошибку {string} и деталь {string}")
    public void thenLastError(int expectedStatus, String expectedError, String expectedDetail) {
        assertEquals(expectedStatus, world.lastStatus);
        assertEquals(expectedError, world.lastJson.get("error").asString());
        assertEquals(expectedDetail, world.lastJson.get("detail").asString());
    }

    @Тогда("последний ответ имеет статус {int} ошибку {string} и деталь идентификатора клиента {string}")
    public void thenLastErrorAccountDetail(int expectedStatus, String expectedError, String externalRef) {
        thenLastError(expectedStatus, expectedError, world.accountId(externalRef));
    }
}
