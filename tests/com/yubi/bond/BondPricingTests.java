package com.yubi.bond;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class BondPricingTests {
    private static int assertions;

    private BondPricingTests() {
    }

    public static void main(String[] args) {
        testDayCounts();
        testScheduleAndAccrual();
        testScheduleAnchorsToMaturity();
        testQuarterlyAndMonthlySchedules();
        testZeroCouponPriceAndYieldSensitivity();
        testDemandElasticity();
        testInvalidInputs();
        testBatchParityAndOrdering();
        testCsvEscaping();
        System.out.println("BondPricingTests: " + assertions + " assertions passed");
    }

    private static void testDayCounts() {
        LocalDate start = LocalDate.of(2024, 1, 1);
        LocalDate nextDay = start.plusDays(1);
        equal(BigDecimal.ONE.divide(BigDecimal.valueOf(360), java.math.MathContext.DECIMAL128),
                DayCountConvention.ACT_360.yearFraction(start, nextDay), "ACT/360");
        equal(BigDecimal.ONE.divide(BigDecimal.valueOf(365), java.math.MathContext.DECIMAL128),
                DayCountConvention.ACT_365F.yearFraction(start, nextDay), "ACT/365F");

        BigDecimal leapBoundary = DayCountConvention.ACT_ACT_ISDA.yearFraction(
                LocalDate.of(2023, 12, 31), LocalDate.of(2024, 1, 2));
        BigDecimal expected = BigDecimal.ONE.divide(BigDecimal.valueOf(365), java.math.MathContext.DECIMAL128)
                .add(BigDecimal.ONE.divide(BigDecimal.valueOf(366), java.math.MathContext.DECIMAL128));
        equal(expected, leapBoundary, "ACT/ACT leap-year boundary");

        equal(BigDecimal.valueOf(29).divide(BigDecimal.valueOf(360), java.math.MathContext.DECIMAL128),
                DayCountConvention.THIRTY_360_US.yearFraction(
                        LocalDate.of(2024, 1, 31), LocalDate.of(2024, 2, 29)),
                "30/360 month end");
        expectThrows(IllegalArgumentException.class,
                () -> DayCountConvention.ACT_360.yearFraction(nextDay, start),
                "reversed day-count dates");
    }

    private static void testScheduleAndAccrual() {
        Bond bond = bond("stub", "2024-01-31", "2025-02-28", "0.06", 2,
                DayCountConvention.ACT_365F, "1000", "1000", "1");
        PricingResult result = new BondPricingEngine().price(request(bond, "2024-03-31", "0.05"));
        check(result.cashFlowCount() == 2, "short first period creates two remaining flows");
        check(result.accruedInterest().signum() > 0, "accrued interest is positive inside coupon period");
        equal(result.cleanPrice().add(result.accruedInterest()), result.dirtyPrice(),
                "dirty price equals clean plus accrued");

        Bond regular = bond("coupon-date", "2023-01-01", "2025-01-01", "0.05", 1,
                DayCountConvention.ACT_365F, "1000", "100", "1");
        PricingResult onCouponDate = new BondPricingEngine().price(
                request(regular, "2024-01-01", "0.04"));
        check(onCouponDate.accruedInterest().signum() == 0,
                "settlement on coupon date has zero accrued interest");
    }

    private static void testScheduleAnchorsToMaturity() {
        Bond bond = bond("anchored", "2023-08-30", "2025-08-30", "0.05", 2,
                DayCountConvention.ACT_365F, "1000", "100", "1");
        List<CouponPeriod> periods = CouponSchedule.generate(bond);
        List<LocalDate> paymentDates = periods.stream().map(CouponPeriod::paymentDate).toList();
        check(paymentDates.equals(List.of(
                        LocalDate.of(2024, 2, 29),
                        LocalDate.of(2024, 8, 30),
                        LocalDate.of(2025, 2, 28),
                        LocalDate.of(2025, 8, 30))),
                "coupon dates remain anchored when maturity day is clipped by February");
    }

    private static void testQuarterlyAndMonthlySchedules() {
        Bond quarterly = bond("quarterly", "2024-01-31", "2025-01-31", "0.04", 4,
                DayCountConvention.ACT_365F, "1000", "100", "1");
        List<CouponPeriod> quarterlyPeriods = CouponSchedule.generate(quarterly);
        check(quarterlyPeriods.size() == 4, "quarterly schedule has four periods");
        check(quarterlyPeriods.get(0).paymentDate().equals(LocalDate.of(2024, 4, 30)),
                "quarterly end-of-month schedule clips April");

        Bond monthly = bond("monthly", "2024-01-31", "2025-01-31", "0.06", 12,
                DayCountConvention.THIRTY_360_US, "1000", "100", "1");
        List<CouponPeriod> monthlyPeriods = CouponSchedule.generate(monthly);
        check(monthlyPeriods.size() == 12, "monthly schedule has twelve periods");
        check(monthlyPeriods.get(0).paymentDate().equals(LocalDate.of(2024, 2, 29)),
                "monthly end-of-month schedule preserves leap February");
    }

    private static void testZeroCouponPriceAndYieldSensitivity() {
        Bond bond = bond("zero", "2023-01-01", "2024-01-01", "0", 1,
                DayCountConvention.ACT_365F, "1000", "100", "1");
        BondPricingEngine engine = new BondPricingEngine();
        PricingResult atFivePercent = engine.price(request(bond, "2023-01-01", "0.05"));
        near(1000.0 / 1.05, atFivePercent.dirtyPrice().doubleValue(), 1e-12, "one-year zero coupon PV");
        check(engine.price(request(bond, "2023-01-01", "0.06")).cleanPrice()
                        .compareTo(atFivePercent.cleanPrice()) < 0,
                "higher yield lowers price");
        check(engine.price(request(bond, "2023-01-01", "-0.01")).cleanPrice()
                        .compareTo(atFivePercent.cleanPrice()) > 0,
                "valid negative yield increases price");
        check(atFivePercent.cashFlowCount() == 1, "maturity principal is counted once");
    }

    private static void testDemandElasticity() {
        Bond bond = bond("elastic", "2024-01-01", "2026-01-01", "0.05", 2,
                DayCountConvention.ACT_365F, "1000", "1000", "2");
        BondPricingEngine engine = new BondPricingEngine();
        PricingResult result = engine.price(request(bond, "2024-01-01", "0.04"));
        double expected = 1000.0 * StrictMath.pow(
                result.cleanPrice().doubleValue() / 1000.0, -2.0);
        near(expected, result.estimatedDemand().doubleValue(), 1e-10, "constant-elasticity demand");
        Bond zeroElasticity = bond("flat", "2024-01-01", "2026-01-01", "0.05", 2,
                DayCountConvention.ACT_365F, "1000", "1000", "0");
        near(1000.0, engine.price(request(zeroElasticity, "2024-01-01", "0.04"))
                .estimatedDemand().doubleValue(), 1e-12, "zero elasticity keeps demand constant");
    }

    private static void testInvalidInputs() {
        expectThrows(IllegalArgumentException.class,
                () -> bond("bad", "2024-01-01", "2025-01-01", "0.05", 3,
                        DayCountConvention.ACT_360, "1000", "100", "1"),
                "unsupported coupon frequency");
        Bond bond = bond("bad-yield", "2024-01-01", "2025-01-01", "0.05", 2,
                DayCountConvention.ACT_360, "1000", "100", "1");
        expectThrows(IllegalArgumentException.class,
                () -> request(bond, "2024-01-01", "-2"), "yield at compounding boundary");
        expectThrows(IllegalArgumentException.class,
                () -> request(bond, "2025-01-01", "0.05"), "settlement on maturity");
    }

    private static void testBatchParityAndOrdering() {
        Bond first = bond("first", "2024-01-01", "2026-01-01", "0.04", 2,
                DayCountConvention.ACT_360, "1000", "100", "1");
        Bond second = bond("second", "2024-01-01", "2027-01-01", "0.06", 2,
                DayCountConvention.ACT_365F, "1000", "200", "0.5");
        List<PricingRequest> requests = List.of(
                request(first, "2024-03-01", "0.05"),
                request(second, "2024-04-01", "0.055"));
        BondPricingEngine engine = new BondPricingEngine();
        List<PricingResult> batch = engine.priceAll(requests);
        check(batch.size() == requests.size(), "batch has one result per input");
        check(batch.get(0).id().equals("first") && batch.get(1).id().equals("second"),
                "batch preserves input order");
        equal(engine.price(requests.get(0)).cleanPrice(), batch.get(0).cleanPrice(),
                "batch result matches single pricing");
        expectThrows(IllegalArgumentException.class, () -> engine.priceAll(null), "null batch");
    }

    private static void testCsvEscaping() {
        check(Csv.parseLine("a,\"b,c\",\"d\"\"e\"").equals(List.of("a", "b,c", "d\"e")),
                "quoted CSV fields and escaped quotes");
        expectThrows(IllegalArgumentException.class, () -> Csv.parseLine("\"unfinished"),
                "unterminated CSV field");
    }

    private static Bond bond(
            String id,
            String issue,
            String maturity,
            String coupon,
            int frequency,
            DayCountConvention convention,
            String referencePrice,
            String referenceDemand,
            String elasticity) {
        return new Bond(id, LocalDate.parse(issue), LocalDate.parse(maturity),
                new BigDecimal(coupon), new BigDecimal("1000"), frequency, convention,
                new BigDecimal(referencePrice), new BigDecimal(referenceDemand), new BigDecimal(elasticity));
    }

    private static PricingRequest request(Bond bond, String settlement, String yield) {
        return new PricingRequest(bond, LocalDate.parse(settlement), new BigDecimal(yield));
    }

    private static void check(boolean condition, String description) {
        assertions++;
        if (!condition) {
            throw new AssertionError(description);
        }
    }

    private static void equal(BigDecimal expected, BigDecimal actual, String description) {
        assertions++;
        if (expected.compareTo(actual) != 0) {
            throw new AssertionError(description + ": expected " + expected + " but was " + actual);
        }
    }

    private static void near(double expected, double actual, double tolerance, String description) {
        assertions++;
        if (StrictMath.abs(expected - actual) > tolerance) {
            throw new AssertionError(description + ": expected " + expected + " but was " + actual);
        }
    }

    private static void expectThrows(
            Class<? extends RuntimeException> expected,
            Runnable action,
            String description) {
        assertions++;
        try {
            action.run();
        } catch (RuntimeException exception) {
            if (expected.isInstance(exception)) {
                return;
            }
            throw new AssertionError(description + ": unexpected exception " + exception, exception);
        }
        throw new AssertionError(description + ": expected " + expected.getSimpleName());
    }
}
