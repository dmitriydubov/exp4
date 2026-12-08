package com.example.billing.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ProrationCalculatorTest {

    @Test
    void roundsUnusedCreditAndProratedChargeSeparatelyWithHalfEven() {
        Plan oldPlan = plan("OLD", BillingCycle.MONTHLY, "10.01", 100L);
        Plan newPlan = plan("NEW", BillingCycle.MONTHLY, "10.03", 100L);
        Subscription sub = sub("OLD", 1, "2027-04-01", "2027-05-01");

        PlanChangeQuote q = ProrationCalculator.quote(
                new ProrationInput(sub, oldPlan, newPlan, 1, LocalDate.of(2027, 4, 16), Money.ZERO));

        assertEquals(30L, q.window().totalDays());
        assertEquals(15L, q.window().remainingDays());
        assertEquals(Money.parse("5.00"), q.amounts().unusedCredit());
        assertEquals(Money.parse("5.02"), q.amounts().proratedCharge());
        assertEquals(Money.parse("0.02"), q.amounts().netAmount());
        assertEquals(Money.ZERO, q.amounts().creditApplied());
        assertEquals(Money.ZERO, q.amounts().creditAdded());
        assertEquals(Money.parse("0.02"), q.amounts().amountDue());
    }

    @Test
    void computesUpgradeDowngradeNeutralAndCreditApplicationBranches() {
        Plan starter = plan("START", BillingCycle.MONTHLY, "30.00", 500L);
        Plan pro = plan("PRO", BillingCycle.MONTHLY, "60.00", 1000L);
        Subscription sub = sub("START", 2, "2027-04-01", "2027-05-01");

        PlanChangeQuote partial = ProrationCalculator.quote(
                new ProrationInput(sub, starter, pro, 2, LocalDate.of(2027, 4, 16), Money.parse("15.00")));
        assertEquals(Money.parse("30.00"), partial.amounts().netAmount());
        assertEquals(Money.parse("15.00"), partial.amounts().creditApplied());
        assertEquals(Money.ZERO, partial.amounts().creditAdded());
        assertEquals(Money.parse("15.00"), partial.amounts().amountDue());

        PlanChangeQuote full = ProrationCalculator.quote(
                new ProrationInput(sub, starter, pro, 2, LocalDate.of(2027, 4, 16), Money.parse("30.00")));
        assertEquals(Money.parse("30.00"), full.amounts().creditApplied());
        assertEquals(Money.ZERO, full.amounts().amountDue());

        PlanChangeQuote excess = ProrationCalculator.quote(
                new ProrationInput(sub, starter, pro, 2, LocalDate.of(2027, 4, 16), Money.parse("50.00")));
        assertEquals(Money.parse("30.00"), excess.amounts().creditApplied());
        assertEquals(Money.ZERO, excess.amounts().amountDue());

        PlanChangeQuote downgrade = ProrationCalculator.quote(
                new ProrationInput(sub, pro, starter, 2, LocalDate.of(2027, 4, 1), Money.parse("10.00")));
        assertEquals(Money.parse("-60.00"), downgrade.amounts().netAmount());
        assertEquals(Money.ZERO, downgrade.amounts().creditApplied());
        assertEquals(Money.parse("60.00"), downgrade.amounts().creditAdded());
        assertEquals(Money.ZERO, downgrade.amounts().amountDue());
    }

    @Test
    void computesNeutralAndAnnualLeapYearMetadata() {
        Plan starter = plan("START", BillingCycle.MONTHLY, "30.00", 500L);
        Plan pro = plan("PRO", BillingCycle.MONTHLY, "60.00", 1000L);
        Subscription sub = sub("START", 2, "2027-04-01", "2027-05-01");

        PlanChangeQuote neutral = ProrationCalculator.quote(
                new ProrationInput(sub, starter, pro, 1, LocalDate.of(2027, 4, 30), Money.parse("25.00")));
        assertEquals("sub-1", neutral.subscriptionId());
        assertEquals("START", neutral.fromPlanCode());
        assertEquals("PRO", neutral.toPlanCode());
        assertEquals(2, neutral.fromSeats());
        assertEquals(1, neutral.toSeats());
        assertEquals(LocalDate.of(2027, 4, 30), neutral.window().effectiveDate());
        assertEquals(LocalDate.of(2027, 5, 1), neutral.window().periodEnd());
        assertEquals(1L, neutral.window().remainingDays());
        assertEquals(Money.ZERO, neutral.amounts().netAmount());
        assertEquals(Money.ZERO, neutral.amounts().creditApplied());
        assertEquals(Money.ZERO, neutral.amounts().creditAdded());
        assertEquals(Money.ZERO, neutral.amounts().amountDue());

        Plan annOld = plan("ANN_1", BillingCycle.ANNUAL, "366.00", 1000L);
        Plan annNew = plan("ANN_2", BillingCycle.ANNUAL, "732.00", 2000L);
        Subscription annSub = sub("ANN_1", 1, "2028-01-01", "2029-01-01");
        PlanChangeQuote leap = ProrationCalculator.quote(
                new ProrationInput(annSub, annOld, annNew, 1, LocalDate.of(2028, 7, 2), Money.ZERO));
        assertEquals(366L, leap.window().totalDays());
        assertEquals(183L, leap.window().remainingDays());
        assertEquals(Money.parse("183.00"), leap.amounts().unusedCredit());
        assertEquals(Money.parse("366.00"), leap.amounts().proratedCharge());
        assertEquals(Money.parse("183.00"), leap.amounts().netAmount());
    }

    private static Plan plan(String code, BillingCycle cycle, String price, long units) {
        return new Plan(code, code, PlanTier.GROWTH, cycle, Money.parse(price), units, Money.parse("0.10"), true);
    }

    private static Subscription sub(String planCode, int seats, String start, String end) {
        return new Subscription(
                "sub-1", "acc-1", planCode, seats, SubscriptionStatus.ACTIVE,
                LocalDate.parse(start), LocalDate.parse(end), Instant.parse("2027-04-01T00:00:00Z"), 1L);
    }
}
