package com.example.billing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.temporal.ChronoUnit;

/**
 * Computes mid-cycle proration amounts with separate HALF_EVEN rounding for credit and charge components.
 */
public final class ProrationCalculator {

    private static final int SCALE = 2;

    private ProrationCalculator() {
    }

    public static PlanChangeQuote quote(ProrationInput input) {
        Subscription sub = input.subscription();
        long totalDays = ChronoUnit.DAYS.between(sub.periodStart(), sub.periodEnd());
        long remainingDays = ChronoUnit.DAYS.between(input.effectiveDate(), sub.periodEnd());
        ProrationWindow window = new ProrationWindow(input.effectiveDate(), sub.periodEnd(), totalDays, remainingDays);
        Money unusedCredit = prorate(input.currentPlan().basePrice().multiply(sub.seats()), remainingDays, totalDays);
        Money proratedCharge = prorate(input.targetPlan().basePrice().multiply(input.targetSeats()), remainingDays, totalDays);
        ProrationAmounts amounts = buildAmounts(unusedCredit, proratedCharge, input.availableCredit());
        return new PlanChangeQuote(
                sub.id(), sub.planCode(), input.targetPlan().code(), sub.seats(), input.targetSeats(), window, amounts
        );
    }

    public static Money minMoney(Money left, Money right) {
        return Money.ofDecimal(left.asBigDecimal().min(right.asBigDecimal()));
    }

    private static ProrationAmounts buildAmounts(Money unusedCredit, Money proratedCharge, Money availableCredit) {
        Money netAmount = proratedCharge.subtract(unusedCredit);
        if (netAmount.isPositive()) {
            Money creditApplied = minMoney(availableCredit, netAmount);
            return new ProrationAmounts(
                    unusedCredit, proratedCharge, netAmount, creditApplied, Money.ZERO, netAmount.subtract(creditApplied));
        }
        Money creditAdded = netAmount.isNegative() ? Money.ZERO.subtract(netAmount) : Money.ZERO;
        return new ProrationAmounts(unusedCredit, proratedCharge, netAmount, Money.ZERO, creditAdded, Money.ZERO);
    }

    private static Money prorate(Money periodCost, long remainingDays, long totalDays) {
        BigDecimal numerator = periodCost.asBigDecimal().multiply(BigDecimal.valueOf(remainingDays));
        return Money.ofDecimal(numerator.divide(BigDecimal.valueOf(totalDays), SCALE, RoundingMode.HALF_EVEN));
    }
}
