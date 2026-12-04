package com.yubi.bond;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

public final class BondPricingEngine {
    private static final MathContext MATH = MathContext.DECIMAL128;

    public PricingResult price(PricingRequest request) {
        Bond bond = request.bond();
        List<CouponPeriod> periods = CouponSchedule.generate(bond);
        BigDecimal accrued = accruedInterest(bond, periods, request.settlementDate());
        BigDecimal dirty = BigDecimal.ZERO;
        int cashFlowCount = 0;
        BigDecimal compoundingBase = BigDecimal.ONE.add(
                request.yield().divide(BigDecimal.valueOf(bond.frequency()), MATH));

        for (CouponPeriod period : periods) {
            if (!period.paymentDate().isAfter(request.settlementDate())) {
                continue;
            }
            BigDecimal cashFlow = period.couponAmount();
            if (period.paymentDate().equals(bond.maturityDate())) {
                cashFlow = cashFlow.add(bond.faceValue(), MATH);
            }
            BigDecimal years = bond.dayCount().yearFraction(request.settlementDate(), period.paymentDate());
            double exponent = years.multiply(BigDecimal.valueOf(bond.frequency()), MATH).doubleValue();
            double discountFactor = StrictMath.pow(compoundingBase.doubleValue(), -exponent);
            if (!Double.isFinite(discountFactor)) {
                throw new ArithmeticException("Discount factor is not finite for bond " + bond.id());
            }
            BigDecimal presentValue = cashFlow.multiply(BigDecimal.valueOf(discountFactor), MATH);
            dirty = dirty.add(presentValue, MATH);
            cashFlowCount++;
        }

        BigDecimal clean = dirty.subtract(accrued);
        if (clean.signum() <= 0) {
            throw new IllegalArgumentException("Clean price must be positive to estimate demand for bond " + bond.id());
        }
        BigDecimal relativePrice = clean.divide(bond.referencePrice(), MATH);
        double demandMultiplier = StrictMath.pow(relativePrice.doubleValue(), -bond.elasticity().doubleValue());
        if (!Double.isFinite(demandMultiplier)) {
            throw new ArithmeticException("Demand estimate is not finite for bond " + bond.id());
        }
        BigDecimal demand = bond.referenceDemand().multiply(BigDecimal.valueOf(demandMultiplier), MATH);

        return new PricingResult(bond.id(), dirty, accrued, clean, demand, cashFlowCount);
    }

    public List<PricingResult> priceAll(List<PricingRequest> requests) {
        if (requests == null) {
            throw new IllegalArgumentException("Pricing request list must not be null");
        }
        return requests.parallelStream()
                .map(this::price)
                .collect(Collectors.toUnmodifiableList());
    }

    private BigDecimal accruedInterest(Bond bond, List<CouponPeriod> periods, LocalDate settlementDate) {
        for (CouponPeriod period : periods) {
            if (!settlementDate.isBefore(period.startDate())
                    && settlementDate.isBefore(period.paymentDate())) {
                BigDecimal elapsed = bond.dayCount().yearFraction(period.startDate(), settlementDate);
                BigDecimal fullPeriod = bond.dayCount().yearFraction(period.startDate(), period.paymentDate());
                if (fullPeriod.signum() == 0) {
                    return BigDecimal.ZERO;
                }
                return period.couponAmount().multiply(elapsed.divide(fullPeriod, MATH), MATH);
            }
        }
        return BigDecimal.ZERO;
    }
}
