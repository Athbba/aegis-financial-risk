# Financial assumptions — Phases 1–3

AEGIS is educational simulation software, not a brokerage or investment adviser. Default assets/prices are deterministic fiction. No real exchange execution, bank or brokerage integration exists. These calculations are not institution-grade forecasts.

## Units, settlement and rounding

USD only; no implicit USD/SAR conversion. Monetary/quantity arithmetic uses Java BigDecimal and PostgreSQL numeric. JSON decimals are strings. Browser Number conversion is only for formatting, chart coordinates and presentation, never financial calculations.

| Value | Policy |
| --- | --- |
| Cash, funding, trade gross, cost basis, marked position value, P/L | USD cents; HALF_EVEN |
| Synthetic close | 4 decimals |
| Quantity | At most 6 decimals; `(0, 1000000]` per order |
| Initial deposit | `[0.01, 1000000000.00]`; one per portfolio |
| Return/allocation percentages | Percentage points with 4 decimals, HALF_EVEN; UI displays 2 |

Trade gross = round(quantity × exact close, 2). Reject a rounded zero gross and excess input precision. BUY deducts gross; SELL adds gross. Fees are zero. Each **aggregate position's** marked value is rounded to cents before summing positions. This can differ by a cent from summing hypothetical individually rounded lot marks; aggregate position rounding is the documented convention. Cash and sell P/L use actual settled records, not recomputed unrounded price products.

## The simulation clock and capital baseline

**All existing and new portfolios begin at the opening of 2022-01-03**, the synthetic dataset's first date. The one initial funding amount is available then, even if the real account was created in 2026. This is a chosen historical-simulation baseline, not a claim that the account existed in the real past. V2 adds persisted `simulation_start_date`; it does not rewrite `created_at`, funding `recorded_at`, cash, orders, lots or audit history. Before the first trade, capital sits in cash.

Dates before that start fail with BEFORE_SIMULATION_START; there is no invented zero balance before inception. The supported horizon ends on 2025-12-31. An omitted valuation date means this latest **dataset** date, not today's wall-clock date or the last nonmissing quote for an asset. No deposit is counted as profit.

Snapshots are end-of-day after all executions with `price_date <= date`. A synthetic reference close is 21:00 UTC; it is not a real exchange session/DST model. `executedAt` is modeled time; `recordedAt` is actual processing time. Trades must progress in nondecreasing historical dates. Knowing later synthetic prices is allowed: this is accounting education, not a predictive strategy evaluation.

Valuations reconstruct the portfolio **as known from the stored records now**, at the requested historical date. They are not bitemporal “what the system knew at an earlier real recording timestamp” reports. Appending a permitted historical execution can change subsequent historical snapshots. Same-day executions all belong to that day's closing snapshot; no intraday valuation API exists.

## Historical accounting and valuation

For historical date d, using the immutable execution records and FIFO sell allocations through d:

- cash(d) = initial deposit − sum(BUY gross) + sum(SELL gross)
- quantity(asset,d) = sum(BUY quantity) − sum(SELL quantity)
- remaining cost(asset,d) = sum(BUY settled gross) − sum(allocated sell cost)
- realized P/L(asset,d) = sum(stored sell realized P/L)
- market value(asset,d) = round(quantity(asset,d) × exact dated close, 2)
- total value(d) = cash(d) + sum(position market values)
- unrealized P/L(asset,d) = market value(asset,d) − remaining cost(asset,d)
- total P/L(d) = realized P/L(d) + unrealized P/L(d) = total value(d) − initial deposit

Present-day `position_lot.remaining_quantity` and `remaining_cost` are **never** used to reconstruct old positions. Buy gross and immutable sell allocations preserve historical cost even after later partial/full sales. End-of-day sums are independent of arbitrary UUID ordering when recording timestamps tie. Execution-time FIFO was already fixed by acquisition time and generated lot sequence in Phase 1.

Closed positions have zero quantity, cost and market value, retain realized P/L, and need no close. The marked-positions API includes closed positions to preserve individual asset performance. A zero remaining cost makes the unrealized return percentage undefined, not infinite or zero. Missing funding or inconsistent accounting fails explicitly rather than silently repairing financial state.

### FIFO policy retained from Phase 1

A buy opens a lot at settled gross cost. Partial consumption q from remaining quantity Q and cost C allocates `round(C × q / Q, 2)`. Final consumption takes all remaining cost. Remaining quantity/cost are reduced by the actual allocation. Realized sale P/L = settled proceeds − allocated costs. A 3-unit USD 1.00 lot consumed one unit at a time allocates 0.33, 0.34, 0.33, preserving the full dollar. The engine checks that P/L reconciles to equity minus capital.

## Simple performance conventions

With one initial deposit and **no subsequent deposits/withdrawals**, since-start return is:

`return_percent(d) = 100 × (total_value(d) − initial_capital) / initial_capital`

For user-selected inclusive endpoints a and b:

`period_change = total_value(b) − total_value(a)`

`period_return_percent = 100 × period_change / total_value(a)`

Both endpoints are end-of-day. The range return excludes changes before/within the first day's closing baseline; since-start return always compares against opening initial capital. A single-date complete range has zero endpoint change but insufficient observations for a trend chart. A zero starting value makes range percentage null with ZERO_START_VALUE; absolute change remains available. No investment-return annualization, time weighting or money weighting is implemented or claimed; Phase 9 adds an index comparison below; Phase 3 annualizes volatility only. If cash flows are added later, this return convention must be revisited before use.

Individual positions expose realized, unrealized and total P/L. `unrealizedReturnPercent` divides unrealized P/L by the **remaining** cost basis, not cumulative portfolio funding. It is not a lifecycle/annualized asset return.

## Exact-date prices, weekends and gaps

Only the exact stored close for that symbol/date is used. No automatic carry-forward or interpolation, including weekends and weekday holes. Unknown is not zero. Cash-only dates are fully valued without price observations. On a date with any unpriced open asset:

- status = MISSING_PRICES, with the missing symbols;
- cash, initial capital, realized P/L, quantities and cost remain known;
- aggregate market value, total equity, unrealized/total P/L and return are null;
- individual priced positions may retain their known values, but no partial aggregate is presented as the portfolio total;
- allocation weights are unavailable, and a period with a missing endpoint has no change/return estimate.

The calendar-day series retains those dates as explicit null points. The chart breaks its line at gaps. The deposited-capital baseline is always identifiable as capital, never a return. Two complete observations are the minimum for the trend chart; even two are merely a comparison, not statistical inference. Intermediate gaps are disclosed even when both endpoints suffice for a simple period return.

Allocation includes cash and open assets: weight = 100 × component market value / total value. Zero total value produces ZERO_TOTAL_VALUE and undefined weights. Individually rounded weights need not sum to exactly 100%. This is composition, not a Phase 3 risk score.

## Required numerical example (test fixtures only)

| Date/event | Cash | Quantity | Cost | Marked value | Equity |
| --- | --- | --- | --- | --- | --- |
| Initial capital | 1000.00 | 0 | 0.00 | 0.00 | 1000.00 |
| 2024-01-02: buy 10 at 10.0000 | 900.00 | 10 | 100.00 | 100.00 | 1000.00 |
| 2024-01-03: sell 4 at 15.0000 | 960.00 | 6 | 60.00 | 90.00 | 1050.00 |
| 2024-01-04: close 12.0000 | 960.00 | 6 | 60.00 | 72.00 | 1032.00 |

Realized P/L = 60 − 40 = 20; unrealized P/L = 72 − 60 = 12; total P/L = 32; since-start return = 3.2000%. Jan 3–4 endpoint change = −18, return = −1.7143%. Both pure unit tests and PostgreSQL service tests execute this scenario. These hand-selected fictional fixture prices are not injected into the application's demo market.

## Dataset, computation limits and omissions

Two datasets are loaded side by side, and neither is ever rewritten.

**Classic (v1).** ALTA/BRIM/COVE data: version `synthetic-v1-seed-73129`, seeds 73129–73131, 1,043 weekday observations each (3,129 total), 2022-01-03 through 2025-12-31. A simple lognormal-style generator models asset-specific volatility, a negative/high-variance 2023 regime and positive drift in other years, with a positive floor. Floating-point is used only to generate fictional paths; stored closes are immediately rounded to four-decimal BigDecimal. Prices are not fitted to real assets and exchange holidays are not modeled. These three paths are statistically independent (daily correlations −0.03 to 0.01), which overstates the benefit of diversifying between them. Startup insertion is transactional, advisory-lock serialized, repeatable and does not overwrite existing observations.

**Factor model (v2).** Version `synthetic-v2-seed-73200`: 16 stocks in eight sectors plus the AEGIDX index fund, 17,731 closes over the same weekdays. Each stock combines a shared market return scaled by its beta, a sector factor and company noise. Seven scripted market shocks have invented dates and sizes. Measured on this dataset, average daily correlation is 0.35 across sectors and 0.55 within a sector; annualized volatility is 12–28% for stocks and 13% for the index, whose worst day is −5.3%. AEGIDX is equal-weighted, rebalanced daily without costs, and can be recomputed from stored closes. Parameters are chosen for plausibility, not fitted to real assets. Betas and correlations are constant, so correlations do not rise in crises beyond the effect of the shared shocks. See [PHASE6_PLAN.md](docs/PHASE6_PLAN.md).

Analytics is bounded to 1,461 inclusive calendar days, 10,000 executions through the end date, and 100 distinct traded assets. Limits are rejected, not silently truncated. Bulk queries plus one chronological accounting pass avoid a database query per chart point. No valuation cache or precomputed snapshots are used, avoiding stale results after trades.

Dividends, splits, corporate actions, interest, taxes, liquidity, settlement delays, leverage, shorts, limit/open orders, FX and external market providers remain absent. All accepted simulated orders fill immediately at the documented close. Phase 3 volatility, historical VaR, drawdown and stress simulation, Phase 7 Expected Shortfall, risk contribution, correlation and VaR backtest, and Phase 8 market-linked stress are specified below. No institution-grade risk forecasts are claimed. The existing HistoricalPriceProvider remains the seam for later licensed data with documented provenance/caching/failure rules; no paid API is required now.


## Phase 3 risk and stress assumptions

The authoritative pre-implementation formulas and fixtures are in [PHASE3_RISK_SPEC.md](docs/PHASE3_RISK_SPEC.md). Risk uses exact persisted closes no later than the selected valuation date, weekdays only. A lookback is 2–1461 inclusive calendar days, clipped at simulation start. Returns require the immediately preceding weekday and current weekday for **every held asset**. Friday-to-Monday is valid; a missing Tuesday cannot be bridged by Monday-to-Wednesday. Any required weekday gap invalidates sample estimates, with missing pairs and symbol/dates returned explicitly.

For fixed marked exposures E_i and total equity V (cash included), portfolio shock return is Σ(E_i/V × asset return_i). Cash contributes zero. Exposures are cents from Phase 2; return divisions keep 18 decimals HALF_EVEN. Sample deviation uses n−1 and at least 30 aligned observations; annual volatility = daily × √252. Only statistical mean/squared deviations/square root use binary floating point; reported percentage volatility has eight decimal places. Accounting and shock losses remain decimal. This dispersion is a risk measure, not a forecast.

One-day VaR sorts hypothetical decimal losses ascending and selects one-based rank ceil(c×n), floored at zero. VaR95 requires 100 observations; VaR99 requires 500. USD is rounded to cents and percentage is computed from the unrounded selected loss / total equity. VaR is not maximum loss: larger or unseen losses remain possible, and the tail estimate is uncertain even at minimum sample sizes. Exposure concentration = sum of squared risky-asset weights in total equity, cash excluded from the sum. It is neither variance attribution nor a risk score.

Maximum drawdown uses the **actual reconstructed equity history**, with each day's historical trades. It reports the largest running-peak-to-later-trough percentage decline and dates. All weekdays in the requested window must be complete; any incomplete weekday makes the entire drawdown unavailable. Weekends are excluded, and two observations are required. Earliest peak/trough win ties. For flat/rising history, decline is zero and both dates are the first eligible day. It describes observed simulated history, whereas VaR examines selected-date exposures.

Positive-equity cash-only portfolios have analytically zero price volatility/VaR without invented observations. Zero equity makes risk percentages unavailable. An unpriced current holding makes current-exposure aggregates and stress unavailable. Every unavailable metric has null values and an explicit reason, rather than a fabricated zero.

Stress leaves quantities/cash fixed and multiplies each selected close by (1 + effective shock/100). Each aggregate position is rounded HALF_EVEN to cents after repricing; individual contributions sum to the total signed change. This may differ by cents from historical risk's unrounded exposure-times-return P/L; the two conventions are deliberate and disclosed. Shocks range −100% to +100%, with at most four decimals, and cannot produce negative prices. Presets are illustrative broad selloff −10%, severe selloff −25%, relief rally +10% for every risky asset. Custom overrides replace the common shock for named held assets. No execution, funding, lot, ledger or audit history is changed.

## Phase 7 risk analytics assumptions

Formulas, minimum samples and acceptance values are in [PHASE7_PLAN.md](docs/PHASE7_PLAN.md). All four analyses reuse the Phase 3 return sample and unavailable states, hold the selected date's exposures fixed and treat cash as riskless.

**Expected Shortfall** averages the worst n × (1 − c) losses, weighting the boundary loss by its fraction, with the same minimum samples as VaR. It is never below VaR. At 99% on the two-year default it averages about five observations, so it is uncertain.

**Risk contribution** is weight × covariance with the portfolio ÷ portfolio variance. Shares sum to 100%, and a negative share offset the other holdings in that sample. The diversification effect compares portfolio volatility with the weighted sum of individual volatilities. **Correlation** is Pearson on daily returns and is undefined for a price that never moved. Both describe one sample. The synthetic data uses constant factor loadings, so its correlations do not rise in a crisis as real ones often do.

**The VaR backtest** uses the full history since simulation start, not the chosen lookback. Each day's estimate comes only from the preceding 250 (95%) or 500 (99%) returns. A breach is a loss strictly above the estimate. Kupiec's test at 5% significance gives the verdict; it ignores clustering, and about five expected breaches at 99% make that verdict weak. The backtest applies current holdings to past prices, so it checks the method, not the user's realized history.

## Phase 8 market-linked stress assumptions

Formulas, states and acceptance values are in [PHASE8_PLAN.md](docs/PHASE8_PLAN.md). The market is the AEGIDX index fund. A holding's sensitivity (beta) is the least-squares slope of its daily returns on the index over all prices since simulation start, with at least 60 returns. The chosen market move × sensitivity is applied under the Phase 3 repricing and rounding rules, floored at −100%.

The margin of error is 1.96 standard errors and assumes steady, independent errors. It describes the estimate of the average relationship, not how far one day can stray from it: the market explains about 22–58% of a v2 stock's daily movement. The generated sensitivities are constant, so a longer sample is better here; real ones change, often in a crisis. AEGIDX contains each v2 stock at 1/16 weight, which slightly raises measured sensitivity. ALTA, BRIM and COVE were generated without market risk and show no clear link.

Replays apply a fall's actual moves to the selected date's holdings, beside an estimate from returns before that fall. The largest fall in the data is about 9% over two days, so larger moves extrapolate beyond the evidence.

## Phase 9 benchmark assumptions

Formulas, states and acceptance values are in [PHASE9_PLAN.md](docs/PHASE9_PLAN.md). The benchmark is AEGIDX: the portfolio's value at the first weekday close in the range, held in the index at its closes without costs. Returns are simple returns between the first and last weekday closes, which is sufficient because portfolios have no later deposits or withdrawals. The difference is in percentage points. The worst drop is the Phase 3 maximum drawdown of each series.

Tracking error is √252 × the sample standard deviation of daily return differences, with at least 30 pairs. It measures how differently the two moved, not which did better. Cash held before the first trade counts in the portfolio's return, so the page offers a comparison from the first trade. A better result over one period is not evidence of skill, and AEGIDX is equal-weighted and rebalanced daily for free, which no real fund can do.

## Phase 10 trading cost assumptions

Formulas and acceptance values are in [PHASE10_PLAN.md](docs/PHASE10_PLAN.md). A portfolio has one cost level, fixed at creation: None (default), Typical (USD 1 per order and a price 0.05% worse) or High (USD 5 and 0.25%). These are teaching values, not a real broker's prices.

A buy settles at quantity × your price plus the fee; a sale settles at quantity × your price minus the fee. The settled amount moves cash and is the FIFO cost or proceeds, so realized and unrealized profit are after costs. Holdings are valued at listed closes, so costs appear as an immediate small loss. A sale always yields at least USD 0.01, by reducing its fee if needed.

Profit before costs is profit after costs plus the fees and slippage paid, for the same trades. It does not estimate what that money might have earned. Slippage does not depend on order size, and the index in the benchmark comparison still has no costs.
