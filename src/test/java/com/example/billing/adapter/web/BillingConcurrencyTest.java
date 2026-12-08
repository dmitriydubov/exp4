package com.example.billing.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.billing.domain.Money;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Multi-threaded Spring Boot + H2 concurrency tests for credit balances, idempotent replays, and plan changes.
 */
@Tag("no-mutate")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BillingConcurrencyTest {

    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Value("${local.server.port}")
    private int port;

    @Test
    void serializesConcurrentCreditGrantsConflictsAndVoidRestorations() throws Exception {
        String sfx = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String planCode = "CONC_" + sfx;
        assertEquals(201, post("/api/plans", planBody(planCode, "45.00", 500)).status());
        String accId = post("/api/accounts", "{\"externalRef\":\"conc-" + sfx + "\",\"name\":\"Conc Org\"}")
                .json().get("id").asString();

        List<Reply> sameKey = runConcurrently(6, i -> post("/api/accounts/" + accId + "/credits",
                "{\"idempotencyKey\":\"same-1\",\"amount\":\"35.00\",\"reason\":\"SLA\"}"));
        assertEquals(1L, sameKey.stream().filter(r -> r.status() == 201 && !r.json().get("replayed").asBoolean()).count());
        assertEquals(5L, sameKey.stream().filter(r -> r.status() == 200 && r.json().get("replayed").asBoolean()).count());
        assertEquals("35.00", get("/api/accounts/" + accId).json().get("creditBalance").asString());

        List<Reply> diffData = runConcurrently(6, i -> post("/api/accounts/" + accId + "/credits",
                "{\"idempotencyKey\":\"race-diff\",\"amount\":\"" + (10 + i) + ".00\",\"reason\":\"Race\"}"));
        assertEquals(1L, diffData.stream().filter(r -> r.status() == 201).count());
        assertEquals(5L, diffData.stream().filter(r -> r.status() == 409
                && "IDEMPOTENCY_CONFLICT".equals(r.json().get("error").asString())).count());

        Reply sub = post("/api/subscriptions",
                "{\"accountId\":\"" + accId + "\",\"planCode\":\"" + planCode + "\",\"seats\":2,\"startDate\":\"2027-04-01\"}");
        assertEquals(201, sub.status());
        String invId = sub.json().get("initialInvoice").get("id").asString();
        String applied = sub.json().get("initialInvoice").get("creditApplied").asString();
        assertTrue(Money.parse(applied).isPositive());

        List<Reply> voids = runConcurrently(6, i -> post("/api/invoices/" + invId + "/void", ""));
        assertEquals(1L, voids.stream().filter(r -> r.status() == 200).count());
        assertEquals(5L, voids.stream().filter(r -> r.status() == 422
                && "INVOICE_NOT_OPEN".equals(r.json().get("error").asString())).count());
        assertEquals(applied, get("/api/accounts/" + accId).json().get("creditBalance").asString());
    }

    @Test
    void serializesConcurrentPlanChangesIdempotencyAndRetryAfterRollback() throws Exception {
        String sfx = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String p1 = "ST_" + sfx;
        String p2 = "PR_" + sfx;
        assertEquals(201, post("/api/plans", planBody(p1, "30.00", 500)).status());
        assertEquals(201, post("/api/plans", planBody(p2, "60.00", 1000)).status());
        String accId = post("/api/accounts", "{\"externalRef\":\"pc-" + sfx + "\",\"name\":\"PC Conc\"}")
                .json().get("id").asString();
        assertEquals(201, post("/api/accounts/" + accId + "/credits",
                "{\"idempotencyKey\":\"g-init\",\"amount\":\"20.00\",\"reason\":\"\uD83D\uDE00" + "a".repeat(199) + "\"}")
                .status());
        Reply created = post("/api/subscriptions",
                "{\"accountId\":\"" + accId + "\",\"planCode\":\"" + p1 + "\",\"seats\":2,\"startDate\":\"2027-04-01\"}");
        String subId = created.json().get("subscription").get("id").asString();
        String initInvId = created.json().get("initialInvoice").get("id").asString();

        // Failed request (UNPAID_INVOICE_EXISTS) rolls back without reserving idempotencyKey
        Reply failed = post("/api/subscriptions/" + subId + "/plan-change",
                "{\"idempotencyKey\":\"retry-after-fail\",\"targetPlanCode\":\"" + p2
                        + "\",\"targetSeats\":2,\"effectiveAt\":\"2027-04-16T10:00:00Z\"}");
        assertEquals(422, failed.status());
        assertEquals(200, post("/api/invoices/" + initInvId + "/pay", "").status());
        assertEquals(201, post("/api/accounts/" + accId + "/credits",
                "{\"idempotencyKey\":\"g-up\",\"amount\":\"25.00\",\"reason\":\"Upgrade pool\"}").status());

        // Concurrent retries with same key and different seats -> 1x 201 + rest 409
        List<Reply> sameKeyRace = runConcurrently(6, i -> post("/api/subscriptions/" + subId + "/plan-change",
                "{\"idempotencyKey\":\"retry-after-fail\",\"targetPlanCode\":\"" + p2
                        + "\",\"targetSeats\":" + (2 + i) + ",\"effectiveAt\":\"2027-04-16T10:00:00Z\"}"));
        assertEquals(1L, sameKeyRace.stream().filter(r -> r.status() == 201).count());
        assertEquals(5L, sameKeyRace.stream().filter(r -> r.status() == 409).count());

        // Concurrent distinct-key plan changes racing on one subscription + shared creditBalance
        Reply winner = sameKeyRace.stream().filter(r -> r.status() == 201).findFirst().orElseThrow();
        String prInvId = winner.json().get("prorationInvoiceId").asString();
        if ("OPEN".equals(get("/api/invoices/" + prInvId).json().get("status").asString())) {
            assertEquals(200, post("/api/invoices/" + prInvId + "/pay", "").status());
        }
        assertEquals(201, post("/api/accounts/" + accId + "/credits",
                "{\"idempotencyKey\":\"g-race2\",\"amount\":\"50.00\",\"reason\":\"Pool\"}").status());
        Money beforeRace = Money.parse(get("/api/accounts/" + accId).json().get("creditBalance").asString());
        List<Reply> distinctRace = runConcurrently(6, i -> post("/api/subscriptions/" + subId + "/plan-change",
                "{\"idempotencyKey\":\"dk-" + i + "\",\"targetPlanCode\":\"" + p2
                        + "\",\"targetSeats\":" + (10 + i) + ",\"effectiveAt\":\"2027-04-16T10:00:00Z\"}"));
        assertTrue(distinctRace.stream().allMatch(r -> r.status() == 201 || r.status() == 422));
        assertTrue(distinctRace.stream().anyMatch(r -> r.status() == 201));
        Money expectedBalance = beforeRace;
        for (Reply r : distinctRace) {
            if (r.status() == 201) {
                expectedBalance = expectedBalance
                        .subtract(Money.parse(r.json().get("creditApplied").asString()))
                        .add(Money.parse(r.json().get("creditAdded").asString()));
            }
        }
        Money finalBalance = Money.parse(get("/api/accounts/" + accId).json().get("creditBalance").asString());
        assertFalse(finalBalance.isNegative());
        assertEquals(expectedBalance, finalBalance);
    }

    private List<Reply> runConcurrently(int threads, IntTask task) throws Exception {
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Reply>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final int idx = i;
                Callable<Reply> work = () -> {
                    ready.countDown();
                    assertTrue(go.await(30, TimeUnit.SECONDS));
                    return task.run(idx);
                };
                futures.add(pool.submit(work));
            }
            assertTrue(ready.await(30, TimeUnit.SECONDS));
            go.countDown();
            List<Reply> replies = new ArrayList<>();
            for (Future<Reply> f : futures) {
                replies.add(f.get(30, TimeUnit.SECONDS));
            }
            return replies;
        } finally {
            pool.shutdownNow();
        }
    }

    private static String planBody(String code, String price, long units) {
        return "{\"code\":\"" + code + "\",\"name\":\"Plan " + code + "\",\"tier\":\"GROWTH\","
                + "\"cycle\":\"MONTHLY\",\"basePrice\":\"" + price + "\",\"includedUnits\":" + units
                + ",\"overageUnitPrice\":\"0.10\"}";
    }

    private Reply get(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        HttpResponse<String> resp = CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
        return new Reply(resp.statusCode(), JSON.readTree(resp.body()));
    }

    private Reply post(String path, String jsonBody) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        HttpResponse<String> resp = CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
        return new Reply(resp.statusCode(), JSON.readTree(resp.body()));
    }

    @FunctionalInterface
    private interface IntTask {
        Reply run(int index) throws Exception;
    }

    private record Reply(int status, JsonNode json) {
    }
}
