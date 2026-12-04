package com.yubi.bond;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

public enum DayCountConvention {
    ACT_ACT_ISDA {
        @Override
        public BigDecimal yearFraction(LocalDate start, LocalDate end) {
            requireOrdered(start, end);
            BigDecimal result = BigDecimal.ZERO;
            LocalDate cursor = start;
            while (cursor.isBefore(end)) {
                LocalDate nextYear = cursor.with(TemporalAdjusters.firstDayOfNextYear());
                LocalDate boundary = nextYear.isBefore(end) ? nextYear : end;
                long days = ChronoUnit.DAYS.between(cursor, boundary);
                result = result.add(
                        BigDecimal.valueOf(days)
                                .divide(BigDecimal.valueOf(Year.isLeap(cursor.getYear()) ? 366 : 365),
                                        MathContext.DECIMAL128),
                        MathContext.DECIMAL128);
                cursor = boundary;
            }
            return result;
        }
    },
    ACT_360 {
        @Override
        public BigDecimal yearFraction(LocalDate start, LocalDate end) {
            return actualDays(start, end).divide(BigDecimal.valueOf(360), MathContext.DECIMAL128);
        }
    },
    ACT_365F {
        @Override
        public BigDecimal yearFraction(LocalDate start, LocalDate end) {
            return actualDays(start, end).divide(BigDecimal.valueOf(365), MathContext.DECIMAL128);
        }
    },
    THIRTY_360_US {
        @Override
        public BigDecimal yearFraction(LocalDate start, LocalDate end) {
            requireOrdered(start, end);
            int startDay = start.getDayOfMonth();
            int endDay = end.getDayOfMonth();
            boolean startIsFebruaryEnd = isLastDayOfFebruary(start);
            boolean endIsFebruaryEnd = isLastDayOfFebruary(end);

            if (startIsFebruaryEnd) {
                startDay = 30;
            }
            if (endIsFebruaryEnd && startIsFebruaryEnd) {
                endDay = 30;
            }
            if (endDay == 31 && startDay >= 30) {
                endDay = 30;
            }
            if (startDay == 31) {
                startDay = 30;
            }

            long days = 360L * (end.getYear() - start.getYear())
                    + 30L * (end.getMonthValue() - start.getMonthValue())
                    + endDay - startDay;
            return BigDecimal.valueOf(days).divide(BigDecimal.valueOf(360), MathContext.DECIMAL128);
        }
    };

    public abstract BigDecimal yearFraction(LocalDate start, LocalDate end);

    private static BigDecimal actualDays(LocalDate start, LocalDate end) {
        requireOrdered(start, end);
        return BigDecimal.valueOf(ChronoUnit.DAYS.between(start, end));
    }

    private static boolean isLastDayOfFebruary(LocalDate date) {
        return date.getMonthValue() == 2 && date.getDayOfMonth() == date.lengthOfMonth();
    }

    private static void requireOrdered(LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new IllegalArgumentException("Day-count dates must not be null");
        }
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("Day-count end date must not precede start date");
        }
    }
}
