package com.example.billing.acceptance;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Controllable UTC Clock bean for deterministic Cucumber acceptance scenarios.
 */
public class MutableTestClock extends Clock {

    private static final Instant DEFAULT_INSTANT = Instant.parse("2027-03-01T00:00:00Z");

    private final AtomicReference<Instant> current = new AtomicReference<>(DEFAULT_INSTANT);

    public void set(Instant instant) {
        current.set(instant);
    }

    public void reset() {
        current.set(DEFAULT_INSTANT);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return current.get();
    }
}
