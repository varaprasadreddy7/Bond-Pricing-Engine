package com.yubi.bond;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BondCsvReader {
    private static final List<String> REQUIRED_COLUMNS = List.of(
            "id", "issue_date", "maturity_date", "settlement_date",
            "coupon_rate", "face_value", "frequency", "day_count", "yield",
            "reference_price", "reference_demand", "elasticity");

    private BondCsvReader() {
    }

    static List<PricingRequest> read(Reader input) throws IOException {
        BufferedReader reader = input instanceof BufferedReader buffered
                ? buffered
                : new BufferedReader(input);
        String headerLine = reader.readLine();
        if (headerLine == null) {
            throw new IllegalArgumentException("Input CSV is empty");
        }
        List<String> headers = new ArrayList<>(Csv.parseLine(headerLine));
        if (!headers.isEmpty() && headers.get(0).startsWith("\uFEFF")) {
            headers.set(0, headers.get(0).substring(1));
        }
        Map<String, Integer> columnIndexes = columnIndexes(headers);
        List<PricingRequest> requests = new ArrayList<>();
        String line;
        int lineNumber = 1;
        while ((line = reader.readLine()) != null) {
            lineNumber++;
            if (line.isBlank()) {
                continue;
            }
            try {
                requests.add(parseRequest(Csv.parseLine(line), columnIndexes));
            } catch (RuntimeException exception) {
                throw new IllegalArgumentException(
                        "Invalid CSV line " + lineNumber + ": " + exception.getMessage(), exception);
            }
        }
        if (requests.isEmpty()) {
            throw new IllegalArgumentException("Input CSV contains no pricing rows");
        }
        return List.copyOf(requests);
    }

    private static Map<String, Integer> columnIndexes(List<String> headers) {
        Map<String, Integer> indexes = new HashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            if (indexes.put(headers.get(index), index) != null) {
                throw new IllegalArgumentException("Duplicate CSV column: " + headers.get(index));
            }
        }
        for (String required : REQUIRED_COLUMNS) {
            if (!indexes.containsKey(required)) {
                throw new IllegalArgumentException("Missing required CSV column: " + required);
            }
        }
        return indexes;
    }

    private static PricingRequest parseRequest(List<String> fields, Map<String, Integer> columns) {
        if (fields.size() != columns.size()) {
            throw new IllegalArgumentException("Expected " + columns.size() + " fields but got " + fields.size());
        }
        Bond bond = new Bond(
                field(fields, columns, "id"),
                parseDate(fields, columns, "issue_date"),
                parseDate(fields, columns, "maturity_date"),
                new BigDecimal(field(fields, columns, "coupon_rate")),
                new BigDecimal(field(fields, columns, "face_value")),
                Integer.parseInt(field(fields, columns, "frequency")),
                DayCountConvention.valueOf(field(fields, columns, "day_count")),
                new BigDecimal(field(fields, columns, "reference_price")),
                new BigDecimal(field(fields, columns, "reference_demand")),
                new BigDecimal(field(fields, columns, "elasticity")));
        return new PricingRequest(
                bond,
                parseDate(fields, columns, "settlement_date"),
                new BigDecimal(field(fields, columns, "yield")));
    }

    private static LocalDate parseDate(List<String> fields, Map<String, Integer> columns, String name) {
        try {
            return LocalDate.parse(field(fields, columns, name));
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid ISO date in " + name, exception);
        }
    }

    private static String field(List<String> fields, Map<String, Integer> columns, String name) {
        return fields.get(columns.get(name)).trim();
    }
}
