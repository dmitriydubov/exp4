package com.example.billing.domain;

public record ProrationAmounts(
        Money unusedCredit,
        Money proratedCharge,
        Money netAmount,
        Money creditApplied,
        Money creditAdded,
        Money amountDue
) {
}
