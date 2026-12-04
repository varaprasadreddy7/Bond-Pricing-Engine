package com.yubi.bond;

import java.math.BigDecimal;
import java.time.LocalDate;

record CouponPeriod(LocalDate startDate, LocalDate paymentDate, BigDecimal couponAmount) {
}
