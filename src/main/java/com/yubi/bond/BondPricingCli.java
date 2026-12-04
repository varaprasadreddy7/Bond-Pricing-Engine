package com.yubi.bond;

import java.io.BufferedWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class BondPricingCli {
    private BondPricingCli() {
    }

    public static void main(String[] args) {
        if (args.length > 1) {
            System.err.println("Usage: java -jar app.jar [input.csv]");
            System.exit(2);
        }
        Path input = args.length == 1 ? Path.of(args[0]) : Path.of("sample-bonds.csv");
        try {
            List<PricingRequest> requests = readRequests(input);
            List<PricingResult> results = new BondPricingEngine().priceAll(requests);
            writeResults(results);
        } catch (IOException | IllegalArgumentException | ArithmeticException exception) {
            System.err.println("Pricing failed: " + exception.getMessage());
            System.exit(2);
        }
    }

    private static List<PricingRequest> readRequests(Path input) throws IOException {
        try (var reader = Files.newBufferedReader(input, StandardCharsets.UTF_8)) {
            return BondCsvReader.read(reader);
        }
    }

    private static void writeResults(List<PricingResult> results) throws IOException {
        BufferedWriter writer = new BufferedWriter(new java.io.OutputStreamWriter(System.out, StandardCharsets.UTF_8));
        writer.write("id,dirty_price,accrued_interest,clean_price,estimated_demand,cash_flow_count");
        writer.newLine();
        for (PricingResult result : results) {
            writer.write(String.join(",",
                    Csv.escape(result.id()),
                    format(result.dirtyPrice()),
                    format(result.accruedInterest()),
                    format(result.cleanPrice()),
                    format(result.estimatedDemand()),
                    Integer.toString(result.cashFlowCount())));
            writer.newLine();
        }
        writer.flush();
    }

    private static String format(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
