package com.example.billing.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.cucumber.java.ru.Дано;
import io.cucumber.java.ru.Когда;
import io.cucumber.java.ru.Тогда;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Step definitions for request-body validation and ordered business refusal precedence of plan changes.
 */
public class PlanChangeRefusalAcceptanceSteps {

    private final AcceptanceWorld world;

    public PlanChangeRefusalAcceptanceSteps(AcceptanceWorld world) {
        this.world = world;
    }

    @Когда("для несуществующей подписки {string} отправляется запрос {string} без поля {string}")
    public void whenMissingFieldForMissingSub(String missingSubId, String suffix, String field) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.remove(field);
        world.sendPostJson("/api/subscriptions/" + missingSubId + suffix, body);
    }

    @Когда("по текущей подписке отправляется запрос {string} с null в поле {string}")
    public void whenNullField(String suffix, String field) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.put(field, null);
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    @Когда("по текущей подписке отправляется запрос {string} с пустой строкой в поле {string}")
    public void whenEmptyField(String suffix, String field) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.put(field, "");
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    @Когда("по текущей подписке отправляется запрос {string} с пустыми строками в полях {string} и {string}")
    public void whenTwoEmptyFields(String suffix, String f1, String f2) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.put(f1, "");
        body.put(f2, "");
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    @Когда("по текущей подписке отправляется запрос {string} с массивом [] в поле {string}")
    public void whenArrayField(String suffix, String field) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.put(field, List.of());
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    @Когда("по текущей подписке отправляется запрос {string} со строкой {string} в поле targetSeats")
    public void whenStringSeats(String suffix, String rawSeats) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.put("targetSeats", rawSeats);
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    @Когда("по текущей подписке отправляется запрос {string} с синтаксически битым JSON {string}")
    public void whenBrokenJson(String suffix, String brokenJson) throws Exception {
        world.sendPost("/api/subscriptions/" + world.lastSubscriptionId + suffix, brokenJson);
    }

    @Когда("по текущей подписке отправляется запрос {string} с числом мест {int}")
    public void whenSeatsValue(String suffix, int seats) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.put("targetSeats", seats);
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    @Когда("по текущей подписке отправляется запрос {string} с некорректным кодом тарифа {string}")
    public void whenInvalidPlanCode(String suffix, String badPlanCode) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.put("targetPlanCode", badPlanCode);
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    @Когда("по текущей подписке отправляется запрос {string} с некорректным временем {string}")
    public void whenInvalidEffectiveAt(String suffix, String badTime) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.put("effectiveAt", badTime);
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    @Когда("по текущей подписке отправляется запрос {string} с граничным значением поля {string} на пределе {int}")
    public void whenAtBoundary(String suffix, String field, int limit) throws Exception {
        sendBoundary(suffix, field, limit);
    }

    @Когда("по текущей подписке отправляется запрос {string} с превышением поля {string} на 1 выше {int}")
    public void whenAboveBoundary(String suffix, String field, int limit) throws Exception {
        sendBoundary(suffix, field, limit + 1);
    }

    @Когда("выполняется HTTP-запрос {string} к маршруту смены тарифа {string} с валидным телом смены")
    public void whenHttpRequestToPlanChangeRoute(String method, String path) throws Exception {
        String body = "GET".equals(method) ? null : AcceptanceWorld.JSON.writeValueAsString(validBody("/plan-change"));
        world.send(method, path, body);
    }

    @Дано("к текущей подписке применено действие {string}")
    public void givenSubscriptionAction(String actionSuffix) throws Exception {
        world.sendPost("/api/subscriptions/" + world.lastSubscriptionId + actionSuffix, "");
        assertEquals(200, world.lastStatus);
    }

    @Когда("по текущей подписке отправляется запрос {string} на тариф {string} для {int} мест на {string}")
    public void whenPlanChangeRequest(String suffix, String targetPlanCode, int seats, String effectiveAt) throws Exception {
        Map<String, Object> body = validBody(suffix);
        body.put("targetPlanCode", targetPlanCode);
        body.put("targetSeats", seats);
        body.put("effectiveAt", effectiveAt);
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    @Тогда("последний ответ имеет статус {int} ошибку {string} и деталь идентификатора текущей подписки")
    public void thenErrorWithSubscriptionId(int status, String error) {
        assertEquals(status, world.lastStatus);
        assertEquals(error, world.lastJson.get("error").asString());
        assertEquals(world.lastSubscriptionId, world.lastJson.get("detail").asString());
    }

    @Тогда("последний ответ имеет статус {int} ошибку {string} и деталь идентификатора стартового счёта")
    public void thenErrorWithInitialInvoiceId(int status, String error) {
        assertEquals(status, world.lastStatus);
        assertEquals(error, world.lastJson.get("error").asString());
        assertEquals(world.initialInvoiceId, world.lastJson.get("detail").asString());
    }

    @Тогда("последний ответ имеет статус {int} ошибку {string} и деталь на 1 больше {long}")
    public void thenErrorWithQuotaPlusOne(int status, String error, long baseQuota) {
        assertEquals(status, world.lastStatus);
        assertEquals(error, world.lastJson.get("error").asString());
        assertEquals(String.valueOf(baseQuota + 1L), world.lastJson.get("detail").asString());
    }

    private void sendBoundary(String suffix, String field, int limit) throws Exception {
        Map<String, Object> body = validBody(suffix);
        if ("targetSeats".equals(field)) {
            body.put(field, limit);
        } else if ("targetPlanCode".equals(field)) {
            body.put(field, "P".repeat(Math.max(1, limit)));
        } else {
            body.put(field, "k".repeat(Math.max(1, limit)));
        }
        world.sendPostJson("/api/subscriptions/" + world.lastSubscriptionId + suffix, body);
    }

    private Map<String, Object> validBody(String suffix) {
        Map<String, Object> body = new LinkedHashMap<>();
        if ("/plan-change".equals(suffix)) {
            body.put("idempotencyKey", world.nextKey("pck"));
        }
        body.put("targetPlanCode", "PRO_M");
        body.put("targetSeats", 3);
        body.put("effectiveAt", "2027-04-16T10:00:00Z");
        return body;
    }
}
