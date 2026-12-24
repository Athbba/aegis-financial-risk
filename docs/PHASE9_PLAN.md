# Phase 9 benchmark comparison — specification before implementation

Established before Phase 9 code. The performance page shows what a portfolio earned but not whether simply holding the market would have earned more, or with a smaller fall on the way. AEGIDX, the Phase 6 index fund, is a natural yardstick. Fees and slippage follow in a separate phase because they change settlement.

## Scope

- Compare the portfolio with AEGIDX over the page's date range: value lines from the same starting amount, returns, difference, worst drops and tracking error.
- A shortcut to compare since the first trade, because capital sits in cash before it.
- New read-only endpoint `GET /api/portfolios/{id}/benchmark?from=&to=`. `/performance` and every existing figure are unchanged. No schema migration, stored result or trade.

**Not in this phase:** fees, slippage, other benchmarks, deposits or withdrawals, risk-adjusted ratios, statistical tests of skill.

## Formulas

**Dates.** The comparison uses weekday closes from the first weekday on or after `from` to the last weekday on or before `to`. Weekends have no closes. Range limits follow `/performance`.

**Values.** V_t is the portfolio's end-of-day value and I_t the AEGIDX close. The benchmark line is B_t = V_0 × I_t / I_0, rounded to cents. It is what the same money would be worth in the index, bought at the first close without costs.

**Returns.** 100 × (V_n / V_0 − 1) and 100 × (I_n / I_0 − 1), rounded to four decimals. The difference is the first minus the second, in percentage points. Portfolios have no later deposits, so a simple return is enough.

**Worst drop.** The Phase 3 maximum drawdown of each series over the same closes.

**Tracking error.** √252 × the sample standard deviation of daily portfolio return minus daily index return. The minimum is 30 daily pairs. It measures how differently the two moved, not which did better.

**States.** `MISSING_VALUATIONS` (any weekday in range without a complete portfolio value), `MISSING_BENCHMARK` (any index close missing), `INSUFFICIENT_OBSERVATIONS` (fewer than two closes) and `ZERO_VALUE`. Results are null with the state. A range long enough for returns but not for tracking error reports only the latter as null.

Values, returns and drops are decimal. The tracking error uses binary floating point, like volatility.

## Limits to state in the product

- Beating the index over one period is not proof of skill.
- A higher return with a larger drop took more risk.
- Cash held before the first trade counts in the portfolio's return.
- AEGIDX is equal-weighted, rebalanced daily and free of costs, so a real fund would do slightly worse.

## Acceptance criteria

Fixed before implementation from an independent Python prototype: USD 10,000 traded at the 2024-01-02 close, valued to 2025-12-31 (522 closes).

| Portfolio, rest in cash | Return | Worst drop | Tracking error |
| --- | --- | --- | --- |
| AEGIDX, 100% | 31.60% | 10.51% | 0% |
| 30% NOVARA, GRIDUM, EMBERA | 40.99% | 15.66% | 9.40% |
| 40% NOVARA, PIXLEN | 48.53% | 13.68% | 12.29% |
| 40% LOAFLY, FLUXIA | 1.41% | 11.33% | 10.08% |

1. The engine reproduces the table within 0.01.
2. A portfolio fully invested in AEGIDX has zero difference and zero tracking error. A cash-only portfolio returns 0%.
3. A hand-calculated case matches for values, returns, drops and difference.
4. The worst drop equals the Phase 3 drawdown over the same dates.
5. Weekend endpoints use the closes inside the range. Each state above is returned as documented.
6. The endpoint is owner-scoped, authenticated and bounded, and changes no financial row. `/performance` is unchanged.
7. The README journey still values at **$997.52**.
8. Desktop and mobile journeys cover the comparison, the first-trade shortcut and an outage, with accessible names, no colour-only meaning and no horizontal page overflow.
