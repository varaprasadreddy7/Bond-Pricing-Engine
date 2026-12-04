package com.yubi.bond;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

public record Bond(
        String id,
        LocalDate issueDate,
        LocalDate maturityDate,
        BigDecimal couponRate,
        BigDecimal faceValue,
        int frequency,
        DayCountConvention dayCount,
        BigDecimal referencePrice,
        BigDecimal referenceDemand,
        BigDecimal elasticity) {

    public Bond {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Bond id must not be blank");
        }
        Objects.requireNonNull(issueDate, "Issue date is required");
        Objects.requireNonNull(maturityDate, "Maturity date is required");
        Objects.requireNonNull(dayCount, "Day-count convention is required");
        Objects.requireNonNull(couponRate, "Coupon rate is required");
        Objects.requireNonNull(faceValue, "Face value is required");
        Objects.requireNonNull(referencePrice, "Reference price is required");
        Objects.requireNonNull(referenceDemand, "Reference demand is required");
        Objects.requireNonNull(elasticity, "Elasticity is required");

        if (!maturityDate.isAfter(issueDate)) {
            throw new IllegalArgumentException("Maturity date must be after issue date");
        }
        if (couponRate.signum() < 0 || faceValue.signum() <= 0) {
            throw new IllegalArgumentException("Coupon rate must be non-negative and face value positive");
        }
        if (frequency != 1 && frequency != 2 && frequency != 4 && frequency != 12) {
            throw new IllegalArgumentException("Frequency must be 1, 2, 4, or 12 coupons per year");
        }
        if (referencePrice.signum() <= 0 || referenceDemand.signum() < 0 || elasticity.signum() < 0) {
            throw new IllegalArgumentException("Reference price must be positive; demand and elasticity non-negative");
        }
    }
}
