package com.yubi.bond;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class BondPricingBenchmark {
    private static final int WARMUP_SIZE = 1_000;
    private static final int MEASURED_SIZE = 10_000;

    private BondPricingBenchmark() {
    }

    public static void main(String[] args) {
        Bond bond = new Bond(
                "synthetic",
                LocalDate.of(2020, 3, 15),
                LocalDate.of(2030, 3, 15),
                new BigDecimal("0.05"),
                new BigDecimal("1000"),
                2,
                DayCountConvention.ACT_365F,
                new BigDecimal("1000"),
                new BigDecimal("500"),
                new BigDecimal("1"));
        PricingRequest request = new PricingRequest(
                bond, LocalDate.of(2025, 3, 15), new BigDecimal("0.045"));
        List<PricingRequest> requests = new ArrayList<>(MEASURED_SIZE);
        for (int i = 0; i < MEASURED_SIZE; i++) {
            requests.add(request);
        }

        BondPricingEngine engine = new BondPricingEngine();
        engine.priceAll(requests.subList(0, WARMUP_SIZE));
        long start = System.nanoTime();
        List<PricingResult> results = engine.priceAll(requests);
        long elapsedNanos = System.nanoTime() - start;
        int cashFlows = results.stream().mapToInt(PricingResult::cashFlowCount).sum();
        double seconds = elapsedNanos / 1_000_000_000.0;

        System.out.printf(
                "JDK=%s processors=%d bonds=%d cash_flows=%d elapsed_ms=%.3f bonds_per_second=%.0f%n",
                System.getProperty("java.version"),
                Runtime.getRuntime().availableProcessors(),
                results.size(),
                cashFlows,
                elapsedNanos / 1_000_000.0,
                results.size() / seconds);
    }
}
