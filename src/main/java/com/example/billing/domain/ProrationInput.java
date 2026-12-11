package com.example.billing.domain;

import java.time.LocalDate;

public record ProrationInput(
        Subscription subscription,
        Plan currentPlan,
        Plan targetPlan,
        int targetSeats,
        LocalDate effectiveDate,
        Money availableCredit
) {
}
