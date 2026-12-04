# High-Precision Bond Pricing Engine

Problem 1 for the Yubi Engineering Campus Challenge. This Java 17 command-line
engine prices fixed-rate bullet bonds from CSV, including coupon schedules,
accrued interest, clean/dirty prices, and a constant-elasticity demand estimate.

## Run end to end

With Docker installed, build the image (which compiles the code and runs the
invariant suite) and start the web app:

```sh
docker build -t yubi-bond-engine . && docker run --rm -p 8080:8080 yubi-bond-engine
```

In Windows PowerShell, use:

```powershell
docker build -t yubi-bond-engine .; if ($?) { docker run --rm -p 8080:8080 yubi-bond-engine }
```

## Run locally

Install JDK 17 and Maven, then run `mvn -B clean package` to compile the
application and execute the invariant suite. Start the server with
`java -jar target/bond-pricing-engine-1.0.0.jar`, then open
<http://127.0.0.1:8080>. The server binds to loopback by default. Stop it with
Ctrl+C. For another port, pass `--port 8081`.

The page can price a bond from the editable form or run all eight bundled
sample cases. The JSON endpoints are `POST /api/price` (form-encoded fields)
and `GET /api/samples`. Pricing runs in the local Java process; there is no
external market-data request. To use the original CSV command-line interface,
run `java -cp target/bond-pricing-engine-1.0.0.jar com.yubi.bond.BondPricingCli
[input.csv]`.

## Execution flow

1. Validate each CSV row and its market/term-sheet fields.
2. Generate coupon periods backwards from maturity, preserving end-of-month
   dates and clipping the first period to issue date.
3. Calculate accrued interest and discount remaining cash flows using the
   selected day-count convention and nominal yield compounding frequency.
4. Report dirty price, accrued interest, clean price, and demand
   `Q = Q0 * (P/P0)^(-e)`.

The immutable pricing requests are independent. Batch pricing uses an
order-preserving parallel stream, so callers can process portfolios without
shared mutable pricing state. `StrictMath.pow` is used for fractional discount
and demand exponents; monetary arithmetic and day-count accumulation use
`BigDecimal` with `DECIMAL128`.

## CSV contract

Input headers (case-sensitive): `id,issue_date,maturity_date,settlement_date,
coupon_rate,face_value,frequency,day_count,yield,reference_price,
reference_demand,elasticity`.

Dates use ISO `yyyy-MM-dd`; rates and yields are decimals (`0.05` means 5%);
frequency is coupons per year (1, 2, 4, or 12); prices and demand are per bond.
Supported day counts: `ACT_ACT_ISDA`, `ACT_360`, `ACT_365F`, `THIRTY_360_US`.
CSV fields may be quoted; each record must fit on one line. Output columns are
`id,dirty_price,accrued_interest,clean_price,estimated_demand,cash_flow_count`.
The bundled `sample-bonds.csv` contains eight scenarios, including leap-year,
quarterly, monthly, zero-coupon, negative-yield, and short-stub cases.

## Architecture and limitations

`DayCountConvention` owns year-fraction rules, `CouponSchedule` creates immutable
periods, `BondPricingEngine` computes prices and demand, and `BondPricingCli`
and `BondPricingWebServer` handle CSV I/O and local HTTP requests. Inputs fail
fast on invalid dates, yields, conventions, or
non-finite calculations; no market-data lookup or holiday-calendar adjustment
is implied. This is a fixed-rate bullet model: it does not implement floating
rates, calls/puts, business-day calendars, ex-coupon rules, taxes, or
instrument-specific settlement conventions.

At 10x input size, schedule generation and per-cash-flow discounting are linear
in total cash flows; parallel batch processing is bounded by available CPU
cores. CSV parsing and output become the likely bottlenecks. A production
deployment should stream records in bounded batches, use a measured executor,
and keep versioned market data and calendars separate from the pricing kernel.

## Verification

`mvn test` runs the dependency-free invariant suite. It checks day-count edge
cases, schedule/accrual identities, price/yield behavior, demand elasticity,
invalid inputs, and stable order/results under batch pricing.
For a reproducible synthetic throughput sample after tests compile, run
`java -cp target/classes:target/test-classes com.yubi.bond.BondPricingBenchmark`
on Linux/macOS (use `;` instead of `:` as the classpath separator on Windows).
