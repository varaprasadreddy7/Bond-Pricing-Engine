package com.yubi.bond;

import java.math.BigDecimal;

public record PricingResult(
        String id,
        BigDecimal dirtyPrice,
        BigDecimal accruedInterest,
        BigDecimal cleanPrice,
        BigDecimal estimatedDemand,
        int cashFlowCount) {
}
