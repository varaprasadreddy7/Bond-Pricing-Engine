package com.yubi.bond;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;

public final class BondPricingWebServer {
    private static final int MAX_REQUEST_BYTES = 8_192;
    private static final BondPricingEngine ENGINE = new BondPricingEngine();

    private BondPricingWebServer() {
    }

    public static void main(String[] args) throws IOException {
        String host = "127.0.0.1";
        int port = 8080;
        for (int i = 0; i < args.length; i++) {
            if ("--host".equals(args[i]) && i + 1 < args.length) {
                host = args[++i];
            } else if ("--port".equals(args[i]) && i + 1 < args.length) {
                port = Integer.parseInt(args[++i]);
            } else {
                throw new IllegalArgumentException("Usage: java -jar app.jar [--host address] [--port number]");
            }
        }
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("Port must be between 1 and 65535");
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(host, port), 0);
        server.createContext("/", BondPricingWebServer::handle);
        server.setExecutor(Executors.newFixedThreadPool(
                Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors()))));
        server.start();
        System.out.println("Bond Pricing Engine available at http://" + host + ":" + port);
    }

    private static void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        if ("/".equals(path) && "GET".equals(method)) {
            servePage(exchange);
            return;
        }
        if ("/api/samples".equals(path) && "GET".equals(method)) {
            serveSamples(exchange);
            return;
        }
        if ("/api/price".equals(path) && "POST".equals(method)) {
            priceForm(exchange);
            return;
        }
        if ("/".equals(path) || "/api/samples".equals(path) || "/api/price".equals(path)) {
            exchange.getResponseHeaders().set("Allow", allowedMethods(path));
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        sendJson(exchange, 404, "{\"error\":\"Not found\"}");
    }

    private static String allowedMethods(String path) {
        return "/api/price".equals(path) ? "POST" : "GET";
    }

    private static void servePage(HttpExchange exchange) throws IOException {
        try (InputStream page = BondPricingWebServer.class.getResourceAsStream("/web/index.html")) {
            if (page == null) {
                sendJson(exchange, 500, "{\"error\":\"Web page resource is missing\"}");
                return;
            }
            byte[] content = page.readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.getResponseHeaders().set("Content-Security-Policy",
                    "default-src 'self'; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'; "
                            + "connect-src 'self'; base-uri 'none'; frame-ancestors 'none'");
            exchange.sendResponseHeaders(200, content.length);
            try (var response = exchange.getResponseBody()) {
                response.write(content);
            }
        }
    }

    private static void serveSamples(HttpExchange exchange) throws IOException {
        List<PricingRequest> requests;
        try (InputStream csv = BondPricingWebServer.class.getResourceAsStream("/sample-bonds.csv")) {
            if (csv == null) {
                sendJson(exchange, 500, "{\"error\":\"Bundled sample CSV is missing\"}");
                return;
            }
            requests = BondCsvReader.read(
                    new java.io.InputStreamReader(csv, StandardCharsets.UTF_8));
        } catch (IOException exception) {
            sendJson(exchange, 500, errorJson("Unable to read sample data: " + exception.getMessage()));
            return;
        } catch (IllegalArgumentException | ArithmeticException exception) {
            sendJson(exchange, 500, errorJson(exception.getMessage()));
            return;
        }
        List<PricingResult> results = ENGINE.priceAll(requests);
        sendJson(exchange, 200, resultsJson(results));
    }

    private static void priceForm(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null
                || !contentType.toLowerCase(Locale.ROOT).startsWith("application/x-www-form-urlencoded")) {
            sendJson(exchange, 415, "{\"error\":\"Expected application/x-www-form-urlencoded\"}");
            return;
        }
        byte[] body = readRequestBody(exchange);
        if (body == null) {
            sendJson(exchange, 413, "{\"error\":\"Request body exceeds 8192 bytes\"}");
            return;
        }
        try {
            Map<String, String> fields = parseForm(new String(body, StandardCharsets.UTF_8));
            PricingRequest request = requestFromForm(fields);
            sendJson(exchange, 200, resultJson(ENGINE.price(request)));
        } catch (IllegalArgumentException | ArithmeticException exception) {
            sendJson(exchange, 400, errorJson(exception.getMessage()));
        }
    }

    private static byte[] readRequestBody(HttpExchange exchange) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[1_024];
        int total = 0;
        int read;
        while ((read = exchange.getRequestBody().read(buffer)) != -1) {
            total += read;
            if (total > MAX_REQUEST_BYTES) {
                return null;
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static Map<String, String> parseForm(String body) {
        Map<String, String> fields = new HashMap<>();
        for (String pair : body.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int separator = pair.indexOf('=');
            String key = decode(separator < 0 ? pair : pair.substring(0, separator));
            String value = decode(separator < 0 ? "" : pair.substring(separator + 1));
            if (fields.put(key, value) != null) {
                throw new IllegalArgumentException("Duplicate form field: " + key);
            }
        }
        return fields;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid URL-encoded form data", exception);
        }
    }

    private static PricingRequest requestFromForm(Map<String, String> fields) {
        String id = required(fields, "id");
        Bond bond = new Bond(
                id,
                parseDate(required(fields, "issueDate"), "issue date"),
                parseDate(required(fields, "maturityDate"), "maturity date"),
                decimal(fields, "couponRate"),
                decimal(fields, "faceValue"),
                integer(fields, "frequency"),
                convention(fields, "dayCount"),
                decimal(fields, "referencePrice"),
                decimal(fields, "referenceDemand"),
                decimal(fields, "elasticity"));
        return new PricingRequest(
                bond,
                parseDate(required(fields, "settlementDate"), "settlement date"),
                decimal(fields, "yield"));
    }

    private static LocalDate parseDate(String value, String label) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid ISO " + label, exception);
        }
    }

    private static String required(Map<String, String> fields, String name) {
        String value = fields.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required field: " + name);
        }
        return value.trim();
    }

    private static BigDecimal decimal(Map<String, String> fields, String name) {
        try {
            return new BigDecimal(required(fields, name));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Field " + name + " must be a decimal number", exception);
        }
    }

    private static int integer(Map<String, String> fields, String name) {
        try {
            return Integer.parseInt(required(fields, name));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Field " + name + " must be an integer", exception);
        }
    }

    private static DayCountConvention convention(Map<String, String> fields, String name) {
        try {
            return DayCountConvention.valueOf(required(fields, name));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported day-count convention", exception);
        }
    }

    private static String resultsJson(List<PricingResult> results) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < results.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append(resultJson(results.get(i)));
        }
        return json.append(']').toString();
    }

    private static String resultJson(PricingResult result) {
        return "{\"id\":" + quote(result.id())
                + ",\"dirtyPrice\":" + result.dirtyPrice().toPlainString()
                + ",\"accruedInterest\":" + result.accruedInterest().toPlainString()
                + ",\"cleanPrice\":" + result.cleanPrice().toPlainString()
                + ",\"estimatedDemand\":" + result.estimatedDemand().toPlainString()
                + ",\"cashFlowCount\":" + result.cashFlowCount()
                + "}";
    }

    private static String errorJson(String message) {
        return "{\"error\":" + quote(message == null ? "Invalid request" : message) + "}";
    }

    private static String quote(String text) {
        StringBuilder result = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            switch (current) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    if (current < 0x20) {
                        result.append(String.format("\\u%04x", (int) current));
                    } else {
                        result.append(current);
                    }
                }
            }
        }
        return result.append('"').toString();
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] content = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, content.length);
        exchange.getResponseBody().write(content);
        exchange.close();
    }

}
