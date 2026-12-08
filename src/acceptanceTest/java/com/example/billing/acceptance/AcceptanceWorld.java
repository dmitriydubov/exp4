package com.example.billing.acceptance;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.Map;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared HTTP client and per-scenario state across Cucumber step definition classes.
 */
@Component
public class AcceptanceWorld {

    static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    private final Environment environment;

    public AcceptanceWorld(Environment environment) {
        this.environment = environment;
    }

    final Map<String, String> accountIds = new HashMap<>();
    final Map<String, String> grantIds = new HashMap<>();
    String lastGrantKey;
    String lastSubscriptionId;
    String initialInvoiceId;
    String lastOverageInvoiceId;
    String lastRenewalInvoiceId;
    String lastProrationInvoiceId;
    String lastPlanChangeId;
    int lastStatus;
    JsonNode lastJson;
    int uniqueCounter;

    void reset() {
        accountIds.clear();
        grantIds.clear();
        lastGrantKey = null;
        lastSubscriptionId = null;
        initialInvoiceId = null;
        lastOverageInvoiceId = null;
        lastRenewalInvoiceId = null;
        lastProrationInvoiceId = null;
        lastPlanChangeId = null;
        lastStatus = 0;
        lastJson = null;
        uniqueCounter = 0;
    }

    String accountId(String externalRef) {
        return accountIds.getOrDefault(externalRef, externalRef);
    }

    String nextKey(String prefix) {
        uniqueCounter++;
        return prefix + "-" + uniqueCounter;
    }

    void sendGet(String path) throws Exception {
        send("GET", path, null);
    }

    void sendPost(String path, String body) throws Exception {
        send("POST", path, body == null ? "" : body);
    }

    void sendPostJson(String path, Map<String, Object> body) throws Exception {
        send("POST", path, JSON.writeValueAsString(body));
    }

    void send(String method, String path, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port() + path));
        HttpRequest.BodyPublisher publisher;
        if (body == null) {
            publisher = HttpRequest.BodyPublishers.noBody();
        } else {
            builder.header("Content-Type", "application/json");
            publisher = HttpRequest.BodyPublishers.ofString(body);
        }
        HttpResponse<String> resp = CLIENT.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString());
        lastStatus = resp.statusCode();
        String raw = resp.body();
        if (raw == null || raw.isBlank()) {
            lastJson = JSON.createObjectNode();
            return;
        }
        try {
            lastJson = JSON.readTree(raw);
        } catch (RuntimeException ignored) {
            lastJson = JSON.createObjectNode();
        }
    }

    JsonNode fetchJson(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port() + path)).GET().build();
        HttpResponse<String> resp = CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            throw new AssertionError("Expected 200 for GET " + path + " but got " + resp.statusCode() + ": " + resp.body());
        }
        return JSON.readTree(resp.body());
    }

    private int port() {
        return Integer.parseInt(environment.getRequiredProperty("local.server.port"));
    }
}
