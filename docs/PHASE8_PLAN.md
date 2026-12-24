# Phase 8 market-linked stress — specification before implementation

Established before Phase 8 code. The Phase 3 stress lab applies one shock to every stock, so a utility falls as hard as a technology company. The Phase 6 dataset gives stocks different market sensitivities, so a market move can now reach each holding by its own amount.

## Scope

- Market move: choose a move of the AEGIDX index fund from −50% to +50%; each holding moves by its estimated sensitivity.
- Sensitivity table: estimate, margin of error and share of movement explained by the market, per holding and for the portfolio.
- Replays: the actual moves of three scripted falls applied to today's holdings, beside what the sensitivities would have estimated beforehand.
- New read-only endpoint `GET /risk/market-stress?date=&movePercent=`. The existing `/risk/stress` is unchanged. No schema migration, stored result or trade.

**Not in this phase:** sector or interest-rate factors, changing sensitivities, per-asset overrides on a market move, benchmark performance comparison, fees and slippage.

## Formulas

**Sample.** Simple returns r_i of every held asset and r_m of AEGIDX over consecutive weekdays from simulation start to the selected date, whatever lookback the Risk Lab uses. A longer sample gives a better estimate here because the generated sensitivities never change. The minimum is 60 returns.

**Sensitivity (beta).** Least-squares slope b_i = Σ(r_i − r̄_i)(r_m − r̄_m) / Σ(r_m − r̄_m)². The portfolio sensitivity is the same slope for Σ w_i r_i, with weights of total equity and cash at zero.

**Margin of error.** 1.96 × √(SSE / (n − 2) / Σ(r_m − r̄_m)²), an approximate 95% range that assumes steady, independent errors.

**Explained share.** R² × 100. A price that never moved has sensitivity 0 and no explained share (null).

**Linked shock.** b_i, rounded to four decimals, × market move, rounded to four decimals and floored at −100%. Repricing, cent rounding and reconciliation follow the Phase 3 stress rules. The result also carries the Phase 3 stress of the same size on every holding, for comparison.

**Replay.** For each fall, the move is last close ÷ close on the weekday before it − 1, for AEGIDX and every holding. "Actual" reprices the selected date's holdings by their actual moves. "Estimated" uses sensitivities from returns strictly before the fall. A fall is listed only if it ended on or before the selected date.

| Fall | First day | Last day |
| --- | --- | --- |
| March 2023 | 2023-03-14 | 2023-03-15 |
| August 2024 | 2024-08-06 | 2024-08-06 |
| April 2025 | 2025-04-08 | 2025-04-09 |

**States.** `MISSING_PRICES`, `MISSING_HISTORY` (including a missing index price), `ZERO_EQUITY`, `CASH_ONLY` and `INSUFFICIENT_OBSERVATIONS`, with null results, except that a cash-only portfolio is repriced unchanged.

Slopes use binary floating point, like volatility. Repricing stays decimal.

## Limits to state in the product

- It covers market moves only, not news about one company or sector.
- Sensitivities are constant in this synthetic data. Real ones change, often in a crisis.
- The largest fall in the data is about 9% over two days, so a 50% move is a rough extrapolation.
- AEGIDX contains each v2 stock at 1/16 weight, which slightly raises measured sensitivity to it.
- ALTA, BRIM and COVE were generated without market risk, so they show no clear link.

## Acceptance criteria

Fixed before implementation from an independent Python prototype on the persisted closes, valued at 2025-12-31 (1,042 returns):

| Asset | Sensitivity | Margin | Explained |
| --- | --- | --- | --- |
| NOVARA | 1.5780 | 0.0846 | 56.24% |
| GRIDUM | 0.7378 | 0.0521 | 42.51% |
| EMBERA | 1.2075 | 0.0980 | 35.95% |
| FLUXIA | 0.4372 | 0.0499 | 22.08% |
| ALTA | 0.0352 | 0.1552 | 0.02% |

| Portfolio, rest in cash | Sensitivity | Market −10% | Mar 2023 actual / estimated | Aug 2024 | Apr 2025 |
| --- | --- | --- | --- | --- | --- |
| 30% NOVARA, GRIDUM, EMBERA | 1.0570 | −10.57% | −7.68% / −6.93% | −4.14% / −4.58% | −9.12% / −9.62% |
| 40% NOVARA, PIXLEN | 1.1900 | −11.90% | −9.17% / −7.26% | −6.02% / −5.08% | −11.15% / −10.76% |
| 40% LOAFLY, FLUXIA | 0.3825 | −3.82% | −2.18% / −2.71% | −1.67% / −1.66% | −3.86% / −3.42% |

1. The engine reproduces the tables: sensitivities within 0.0001, percentages within 0.01.
2. Every v2 sensitivity is within 0.10 of the generating beta ÷ the average beta.
3. Averaged over the three falls and 16 stocks, the estimate misses the actual move by 1.06 percentage points, against 2.36 when every stock gets the market's move.
4. AEGIDX has sensitivity 1, margin 0 and 100% explained. A hand-calculated case matches.
5. Changing any price from the first day of a fall onward leaves that fall's estimated sensitivities unchanged.
6. A linked shock never takes a price below zero, and contributions reconcile to the total.
7. Every state above is returned as documented; moves outside ±50% or with more than four decimals are rejected.
8. The endpoint is owner-scoped, authenticated and bounded, and changes no financial row. `/risk/stress` results are unchanged.
9. The README journey still values at **$997.52**.
10. Desktop and mobile journeys cover the new mode with accessible names, no colour-only meaning, no clipped cards and no horizontal page overflow.
