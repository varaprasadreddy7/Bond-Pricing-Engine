# Submission Header: Problem 1 – High-Precision Bond Pricing Engine

Candidate Name: [Gajjala Vara Prasad Reddy]  
Institution & Roll Identifier: [ VIT-AP & 23BCE20169]  
GitHub Repository Link: [https://github.com/varaprasadreddy7/Bond-Pricing-Engine]  
Target Commit Hash: [5be99a60d6c873aae0211bb644a60667997680d0]

## 1. Problem Definition

Price fixed-rate bullet bonds reproducibly from term-sheet and market inputs.
The engine must honor coupon schedules and day-count conventions, separate
clean and dirty prices, accrue interest at settlement, and estimate demand
response to price.

## 2. Solution Approach with usecase

The caller supplies bond terms, settlement, yield, and a reference demand/price
in CSV. The CLI validates the rows, calculates each bond, and emits result rows
for downstream evaluation. Immutable requests may also be priced as an
order-preserving parallel batch. We chose a small CSV interface and no runtime
libraries for easy review and reproducible execution; this sacrifices richer
market-data integration and complex term-sheet features.

## 3. User Interface Design

Command-line CSV input and CSV output; errors include the input line and are
written to standard error. See README for the schema and one-command Docker
execution.

## 4. System Architecture & Technical Approach

For cash flow `CF_i`, dirty price is
`sum(CF_i / (1 + y/f)^(f * tau_i))`, where `y` is nominal annual yield, `f` is
coupon frequency, and `tau_i` is the selected year fraction from settlement
to payment. Clean price is dirty price less accrued interest. Demand uses the
constant-elasticity model `Q = Q0 * (P/P0)^(-e)`. `BigDecimal`/DECIMAL128 is
used for cash-flow and fraction arithmetic; `StrictMath.pow` evaluates
fractional exponents. The schedule is generated backwards from maturity with
end-of-month preservation and a potentially short first period.

## 5. Invariants, Concurrency & Edge Conditions

Invalid term dates, unsupported coupon frequency, non-positive reference price,
negative demand/elasticity, and yields at or below `-frequency` are rejected.
Settlement must be on/after issue and before maturity. For valid positive
clean prices, `dirty = clean + accrued`; prices are deterministic for the same
inputs. Batch work shares no mutable pricing state and preserves input order.
Tests target leap years, month ends, stub periods, settlement boundaries,
negative/invalid yields, demand monotonicity, and batch parity.

## 6. Empirical Benchmarks & Performance Metrics

On this Windows host with OpenJDK 17.0.10 and 12 reported processors, the
synthetic benchmark priced 10,000 bonds (10 semiannual remaining cash flows
each) after a 1,000-bond warm-up: 100,000 cash flows in 559.810 ms, or about
17,863 bonds/second. Each synthetic bond has a 2020-03-15 issue date,
2030-03-15 maturity, 2025-03-15 settlement, 5% coupon, 1,000 face value,
semiannual frequency, ACT/365F, 4.5% yield, 1,000 reference price, 500
reference demand, and elasticity 1. This is one warm-JVM batch measurement, not
a latency percentile or SLA. The sample is synthetic, not market data, and the
result is hardware/JVM dependent. The Docker build runs the invariant suite
before sample pricing.

## 7. Trade-Off Analysis & Scalability Limits

Decimal arithmetic improves auditability but costs more than primitive
floating-point arithmetic. Fractional powers use `StrictMath` and therefore
retain floating-point rounding in discount factors. Processing scales linearly
with cash flows; the parallel batch API uses the common fork-join pool. At 10x
scale, CSV parsing/output and CPU saturation are likely bottlenecks. Profile
first; then stream bounded batches and use a dedicated, measured executor.
Floating-rate, option-bearing, holiday-adjusted, and ex-coupon bonds are
outside this version's model.

## 8. AI Assistance Audit Log

AI development utility: Copilot SDK in VS Code. An AI-generated first-pass
frequency guard accepted any integer that evenly divided 12, which
unintentionally allowed three coupons per year despite the stated supported
set of 1, 2, 4, and 12. The invalid-frequency invariant test exposed the
mismatch; the guard now accepts only those four documented frequencies.
Candidate should add any other tools used during their own development.
