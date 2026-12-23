# Phase 6 market data — specification before implementation

Established before Phase 6 code. The Phase 3 risk engine is sound, but its input is not realistic: ALTA, BRIM and COVE are generated independently, with measured daily return correlations between −0.03 and 0.01. Real equities share market risk, so an equal split across the three keeps only about 61% of average single-asset volatility and diversification looks better than it should. This phase adds a second synthetic dataset with shared risk factors. It changes no accounting, valuation or risk formula.

## Scope

- Add 16 fictional stocks (two in each of eight sectors) and one index fund as dataset `synthetic-v2-seed-73200`.
- Keep `synthetic-v1-seed-73129` byte-for-byte. ALTA, BRIM and COVE stay tradable, labelled as the classic uncorrelated set; existing portfolios depend on them and they are a useful comparison.
- Additive rows only. No schema migration, price update or deletion. The existing loader's insert-if-absent rule applies to both datasets.
- Load the trade ticket's asset list from the API, grouped by sector, instead of three hard-coded options.

**Not in this phase:** real market data, exchange holidays, dividends, splits, fees, slippage, benchmark comparison, Expected Shortfall, correlation matrices or factor-based stress. The index fund prepares for a benchmark but is an ordinary tradable asset here.

## Symbols

All v2 symbols have six letters. US-listed equity tickers have at most five, so none can be mistaken for one. Names are invented and marked "(fictional)"; resemblance to any organization is unintended.

| Sector | Symbol | Beta | Sector vol | Company vol | Initial price |
| --- | --- | --- | --- | --- | --- |
| Technology | NOVARA | 1.35 | .006 | .011 | 140 |
| Technology | PIXLEN | 1.25 | .006 | .010 | 85 |
| Infrastructure | GRIDUM | 0.70 | .004 | .006 | 60 |
| Infrastructure | SPANTA | 0.80 | .004 | .007 | 95 |
| Energy | EMBERA | 1.05 | .010 | .010 | 48 |
| Energy | TIDEON | 0.95 | .010 | .011 | 72 |
| Financials | LEDGRA | 1.15 | .006 | .007 | 110 |
| Financials | TILLMO | 1.20 | .006 | .009 | 54 |
| Healthcare | VITARO | 0.75 | .005 | .008 | 130 |
| Healthcare | CURELL | 0.65 | .005 | .010 | 66 |
| Consumer Staples | LOAFLY | 0.50 | .004 | .006 | 58 |
| Consumer Staples | SOAPEN | 0.55 | .004 | .006 | 77 |
| Consumer Discretionary | ROAMIO | 1.25 | .006 | .011 | 90 |
| Consumer Discretionary | DECKLY | 1.15 | .006 | .010 | 42 |
| Utilities | FLUXIA | 0.40 | .004 | .006 | 64 |
| Utilities | DAMORA | 0.45 | .004 | .006 | 51 |
| Index fund | AEGIDX | — | — | — | 100 |

## Price model

For weekday t after the first, with independent standard normal draws z:

- Market: M_t = μ + σ·z_market. Normal regime μ = .00055, σ = .0075. Turbulent regime (2023-01-01 to 2023-09-30) μ = −.0009, σ = .0125.
- Scripted shocks **replace** M_t: 2023-03-14 −5.5%, 2023-03-15 −3.0%, 2023-03-17 +2.5%, 2024-08-06 −4.5%, 2025-04-08 −6.0%, 2025-04-09 −5.0%, 2025-04-14 +5.5%. The months echo well-known periods of market stress; dates and sizes are invented and reproduce no real observation. The market draw is still consumed on shock days, so shocks do not shift later draws.
- Stock log return: beta·M_t + sectorVol·z_sector + companyVol·z_company − ½(sectorVol² + companyVol²).
- Close = round(previous **rounded** close × exp(log return), 4 decimals, HALF_EVEN), floored at 1. The first close is the initial price.
- Index close = round(previous rounded index close × (1 + mean of the 16 simple returns), 4 decimals, HALF_EVEN), using decimal division at scale 18. This is an equal-weighted, daily-rebalanced index without costs, so it can be recomputed from persisted closes alone.

Each factor and company has its own `java.util.Random` stream: market 73200; sector k 73200000 + k with sectors in alphabetical order; company i 73200100 + i in the table order above. `Random.nextGaussian` and `StrictMath` have specified results, so output does not depend on platform. Floating point only creates fictional paths; persisted closes are decimal.

The seed was picked from five prototype seeds, all of which met the correlation and volatility targets below. Index returns differed widely between them (−24% to +29%), so the resulting path is one example, not an expected return.

## Acceptance criteria

Fixed before implementation, measured on all 1,042 daily returns:

1. The v1 dataset has 3,129 closes with SHA-256 `282c0eea2e32d5624edbe67a6a3a517efea71627ffac8a5c0b7d3ea610f2ab0a` over `symbol,date,close\n`.
2. v2 has 17 × 1,043 = 17,731 closes: weekdays only, positive, four decimals, reproducible. A recorded checksum prevents silent changes after release.
3. Mean pairwise correlation is .30–.45 across sectors and .50–.65 within a sector.
4. Annualized volatility is 11–17% for the index and 8–35% for every stock.
5. The worst index day is between −4% and −7% and is a scripted shock.
6. An equal split of NOVARA, GRIDUM and EMBERA keeps 70–85% of average single-asset volatility, against about 61% for v1.
7. Every index close equals the documented decimal recalculation from persisted constituent closes.
8. Loading v2 into a database that holds only v1 and a traded portfolio changes no existing asset, price, order, lot, allocation, ledger or audit row, and no valuation.
9. The README journey still values at **$997.52**. v2 assets and the index can be traded, valued and analyzed for risk.
10. The browser lists every asset by sector, keeps ALTA as the default and passes the existing desktop/mobile journeys.
