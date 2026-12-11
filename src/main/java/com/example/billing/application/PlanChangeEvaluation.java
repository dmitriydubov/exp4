package com.example.billing.application;

import com.example.billing.domain.Account;
import com.example.billing.domain.Plan;
import com.example.billing.domain.PlanChangeQuote;
import com.example.billing.domain.Subscription;
import java.time.Instant;

record PlanChangeEvaluation(
        Subscription subscription,
        Account account,
        Plan currentPlan,
        Plan targetPlan,
        Instant effectiveInstant,
        PlanChangeQuote quote
) {
}
