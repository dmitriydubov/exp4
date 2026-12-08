package com.example.billing.acceptance;

import io.cucumber.java.Before;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Truncates relational tables and resets clock/world state between scenarios so runs remain isolated.
 */
public class AcceptanceStateHook {

    private final JdbcClient jdbc;
    private final MutableTestClock clock;
    private final AcceptanceWorld world;

    public AcceptanceStateHook(JdbcClient jdbc, MutableTestClock clock, AcceptanceWorld world) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.world = world;
    }

    @Before
    public void cleanDatabase() {
        clock.reset();
        world.reset();
        jdbc.sql("DELETE FROM plan_changes").update();
        jdbc.sql("DELETE FROM credit_ledger").update();
        jdbc.sql("DELETE FROM invoice_lines").update();
        jdbc.sql("DELETE FROM invoices").update();
        jdbc.sql("DELETE FROM usage_records").update();
        jdbc.sql("DELETE FROM subscriptions").update();
        jdbc.sql("DELETE FROM accounts").update();
        jdbc.sql("DELETE FROM plans").update();
        jdbc.sql("DELETE FROM audit_events").update();
    }
}
