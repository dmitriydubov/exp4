package com.example.billing.application;

import java.time.Clock;

/**
 * Shared infrastructure collaborators used across transactional application services.
 */
public record ServiceRuntime(AuditService audit, IdGenerator ids, Clock clock) {
}
