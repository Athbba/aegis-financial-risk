# Phase 10 fees and slippage — specification before implementation

Established before Phase 10 code. Trades have been free and always at the listed close, so frequent trading looks better than it is. This phase adds an optional cost per order. It changes settlement and the schema, so existing portfolios, orders and the rollback path must be unaffected.

## Scope

- A cost level is chosen when a portfolio is created and cannot be changed afterwards.
- The order form shows the listed price, your price, the fee and the total before you submit.
- The performance page shows total costs, and profit before and after them.

| Level | Fee per order | Price against you |
| --- | --- | --- |
| None (default, and every existing portfolio) | $0.00 | 0% |
| Typical | $1.00 | 0.05% |
| High | $5.00 | 0.25% |

These levels are teaching values, not the prices of any real broker.

**Not in this phase:** taxes, dividends, slippage that grows with order size, percentage commissions, costs on the benchmark, changing a level later, deposits or withdrawals.

## Settlement

For quantity q, listed close p, fee f and slippage rate s, all in decimal with HALF_EVEN rounding:

- Your price = p × (1 + s) for a buy or p × (1 − s) for a sale, to four decimals.
- Traded value = q × your price, to cents.
- Slippage = the difference between traded value and q × p to cents.
- A buy settles at traded value + f. A sale settles at traded value − f.
- A sale can always go through: its traded value is at least $0.01 and its fee is reduced so that at least $0.01 is received.
- A buy that cannot be covered with its costs is rejected with `INSUFFICIENT_CASH`.

The settled amount moves cash, becomes the cost basis of a buy, and is the proceeds of a sale. Realized profit is therefore after costs with the existing FIFO rules. Holdings are still valued at listed closes, so a new purchase shows its cost as a small loss straight away.

**Profit before costs** = profit after costs + fees + slippage, for the same trades up to the valuation date. This is exact. It does not include what that money might have earned if it had stayed invested.

## Schema (V4, additive)

- `portfolio.cost_level`, not null, default `NONE`.
- `executed_order.listed_price` (null when equal to the execution price), `fee` and `slippage`, not null, default 0.
- `gross_amount` keeps its meaning as the settled amount, and `execution_price` is the price you got. Ledger, FIFO, reconciliation and the encrypted-restore check need no change.

**Rollback.** The pinned earlier version ignores the new columns and still reconciles, because cash, lots and ledger use the settled amount. Orders placed during a rollback are free, even in a portfolio with a cost level.

Reconciliation gains one check: settled amount, fee and slippage together equal quantity × listed price for every order.

## Acceptance criteria

Fixed before implementation from an independent Python prototype.

| Order | Level | Your price | Fee | Slippage | Settled |
| --- | --- | --- | --- | --- | --- |
| Buy 10 at 100 | Typical | 100.0500 | 1.00 | 0.50 | 1,001.50 |
| Sell 10 at 100 | Typical | 99.9500 | 1.00 | 0.50 | 998.50 |
| Buy 3 at 33.3333 | High | 33.4166 | 5.00 | 0.25 | 105.25 |
| Sell 0.01 at 3 | High | 2.9925 | 0.02 | 0.00 | 0.01 |

USD 10,000 moved between NOVARA and LEDGRA every 21 weekday closes from 2024-01-02 (49 orders), valued on 2025-12-31:

| Level | Fees | Slippage | Final value |
| --- | --- | --- | --- |
| None | 0.00 | 0.00 | 16,258.36 |
| Typical | 49.00 | 325.38 | 15,803.11 |
| High | 245.00 | 1,525.17 | 14,091.36 |

1. The settlement code reproduces both tables exactly.
2. With no level given, orders, API values and the README journey (**$997.52**) are as before.
3. Cash, ledger, lots and performance agree after buys and sales with costs, and reconciliation reports `CONSISTENT`.
4. Profit before costs equals the profit of the same trades in a cost-free portfolio.
5. Repeating an order with the same key returns the original with its costs and charges nothing again.
6. V3 data is unchanged by the migration except for the new defaults.
7. The CI rehearsal places an order with costs, rolls back, trades on the earlier version, returns, and reconciles each time.
8. Desktop and mobile journeys cover choosing a level, the order preview matching the settled amounts, history and the cost summary, with accessible names and no horizontal page overflow.
