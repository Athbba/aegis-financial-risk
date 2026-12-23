# Phase 7 risk analytics — specification before implementation

Established before Phase 7 code. VaR marks where the worst days start, but not how bad they are, which holding causes them, or whether the estimate held up. The Phase 6 dataset has shared market risk and scripted shocks, so those questions now have meaningful answers. This phase adds four read-only analyses to the Risk Lab.

## Scope

- Expected Shortfall at 95% and 99%, risk contribution per holding, and a correlation matrix: new fields in the existing `/risk/summary` analysis.
- A VaR backtest: new endpoint `/risk/backtest?date=`, because it needs the full price history rather than the chosen lookback.
- No schema migration, stored result, trade or change to an existing metric.

**Not in this phase:** beta-linked stress, benchmark comparison, breach-clustering (independence) tests, parametric or Monte Carlo VaR, fees and slippage.

## Shared inputs

All four use the Phase 3 sample: consecutive weekday returns of every held asset, applied to the selected date's exposures, with cash at zero return. The Phase 3 states apply unchanged: `MISSING_PRICES`, `MISSING_HISTORY`, `ZERO_EQUITY`, `CASH_ONLY`, `INSUFFICIENT_OBSERVATIONS`. An unavailable value is null with its reason, never zero.

## Formulas

**Expected Shortfall.** Sort the n decimal losses from worst to best. The tail holds t = n × (1 − c) observations, usually not a whole number. Average the worst floor(t) losses plus the next loss weighted by the fraction t − floor(t), divide by t, and floor at zero. The minimum sample matches VaR: 100 for 95%, 500 for 99%. With the nearest-rank VaR in use, ES ≥ VaR always holds.

**Risk contribution.** With weights w_i of total equity and portfolio return r_p = Σ w_i r_i, holding i contributes w_i × Cov(r_i, r_p) / Var(r_p). Shares sum to 100%. A negative share means the holding offset the others in this sample. Cash contributes zero. The minimum sample is 30. A portfolio that never moved returns `ZERO_VOLATILITY`.

**Diversification effect.** 1 − σ_p / Σ w_i σ_i: how much lower portfolio volatility is than the weighted sum of the holdings' own volatilities.

**Correlation.** Pearson correlation of daily returns for each pair of holdings, minimum sample 30. A holding whose price never changed has undefined correlation, reported as null.

**Backtest.** Take every return from simulation start to the selected date, using the selected date's exposures. For each day after the first W, estimate VaR from the W returns immediately before it and compare it with that day's loss. A breach is a loss strictly greater than the estimate. The day itself and later days never enter its estimate.

| Confidence | Window W | Minimum tested days | Minimum returns |
| --- | --- | --- | --- |
| 95% | 250 | 100 | 350 |
| 99% | 500 | 250 | 750 |

Kupiec's proportion-of-failures statistic compares x breaches in N days with p = 1 − c:
LR = −2 ln[(1−p)^(N−x) p^x] + 2 ln[(1−x/N)^(N−x) (x/N)^x]. Above 3.841, the 5% critical value of chi-square with one degree of freedom, the verdict is `TOO_MANY` or `TOO_FEW`. Otherwise it is `CONSISTENT`.

ES, portfolio losses and breach comparisons stay decimal. Covariance, correlation and the Kupiec logarithms use binary floating point, like the existing volatility.

## Limits to state in the product

- The backtest applies today's holdings to past prices. It checks the method, not the user's trading history.
- It counts breaches and does not test whether they cluster.
- At 99% about five breaches are expected, so that verdict is weak evidence.
- Contributions and correlations describe one sample and are not forecasts.

## Acceptance criteria

Fixed before implementation from an independent Python prototype on the persisted closes, for equity split 30% to each of three holdings with 10% cash, valued at 2025-12-31 with the default 730-day lookback:

| | NOVARA, GRIDUM, EMBERA | ALTA, BRIM, COVE |
| --- | --- | --- |
| VaR95 / ES95 | 1.48% / 2.16% | 1.50% / 1.95% |
| VaR99 / ES99 | 2.24% / 3.58% | 2.06% / 2.68% |

1. The engine reproduces those values to two decimals.
2. The backtest finds 44 breaches in 792 days at 95% and 5 in 542 at 99% for the first portfolio, both `CONSISTENT`.
3. ES ≥ VaR for every tested sample. Hand-calculated whole and fractional tails match.
4. Risk shares sum to 100% within rounding, a hand-calculated two-asset case matches, and a hedging asset gets a negative share.
5. The correlation matrix is symmetric with a unit diagonal and values within −1 to 1.
6. Changing any later price leaves every earlier backtest point unchanged.
7. Missing prices or history, short samples, cash-only and constant-price portfolios return the documented states.
8. The new endpoint is owner-scoped, authenticated and bounded, and changes no financial row.
9. Existing metrics and the README journey's **$997.52** are unchanged.
10. Desktop and mobile journeys show all four analyses with accessible names, no colour-only meaning and no horizontal page overflow.
