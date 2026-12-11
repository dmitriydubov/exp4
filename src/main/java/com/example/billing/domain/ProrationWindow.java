package com.example.billing.domain;

import java.time.LocalDate;

public record ProrationWindow(
        LocalDate effectiveDate,
        LocalDate periodEnd,
        long totalDays,
        long remainingDays
) {
}
