package com.yubi.bond;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class CouponSchedule {
    private CouponSchedule() {
    }

    static List<CouponPeriod> generate(Bond bond) {
        int monthsPerPeriod = 12 / bond.frequency();
        boolean endOfMonth = bond.maturityDate().getDayOfMonth() == bond.maturityDate().lengthOfMonth();
        List<CouponPeriod> reversed = new ArrayList<>();
        LocalDate paymentDate = bond.maturityDate();
        int periodsBack = 0;

        while (paymentDate.isAfter(bond.issueDate())) {
            periodsBack++;
            LocalDate candidateStart = bond.maturityDate().minusMonths((long) monthsPerPeriod * periodsBack);
            if (endOfMonth) {
                candidateStart = YearMonth.from(candidateStart).atEndOfMonth();
            }
            LocalDate startDate = candidateStart.isBefore(bond.issueDate())
                    ? bond.issueDate()
                    : candidateStart;
            BigDecimal couponAmount = couponAmount(bond, startDate, paymentDate, candidateStart);
            reversed.add(new CouponPeriod(startDate, paymentDate, couponAmount));
            paymentDate = startDate;
        }

        Collections.reverse(reversed);
        return List.copyOf(reversed);
    }

    private static BigDecimal couponAmount(
            Bond bond,
            LocalDate startDate,
            LocalDate paymentDate,
            LocalDate expectedStartDate) {
        BigDecimal annualCoupon = bond.faceValue().multiply(bond.couponRate(), MathContext.DECIMAL128);
        if (startDate.equals(expectedStartDate)) {
            return annualCoupon.divide(BigDecimal.valueOf(bond.frequency()), MathContext.DECIMAL128);
        }
        return annualCoupon.multiply(
                bond.dayCount().yearFraction(startDate, paymentDate),
                MathContext.DECIMAL128);
    }
}
