package com.yubi.bond;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

public record PricingRequest(Bond bond, LocalDate settlementDate, BigDecimal yield) {
    public PricingRequest {
        Objects.requireNonNull(bond, "Bond is required");
        Objects.requireNonNull(settlementDate, "Settlement date is required");
        Objects.requireNonNull(yield, "Yield is required");
        if (settlementDate.isBefore(bond.issueDate()) || !settlementDate.isBefore(bond.maturityDate())) {
            throw new IllegalArgumentException("Settlement must be on/after issue and before maturity");
        }
        if (yield.compareTo(BigDecimal.valueOf(-bond.frequency())) <= 0) {
            throw new IllegalArgumentException("Yield must be greater than negative coupon frequency");
        }
    }
}
