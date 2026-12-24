# Phase 11 sample portfolio — specification before implementation

Established before Phase 11 code. A new account opens to an empty page, so nearly every feature stays hidden until someone makes several sensible trades. One click should show the whole application working.

## Scope

- **Try a sample portfolio** on the empty page creates "Sample portfolio" with USD 100,000, Typical costs and the nine trades below.
- `POST /api/portfolios/sample`, authenticated and CSRF-protected, returns the new portfolio. It takes no input.
- The trades go through the same service, rules and records as any other order, in one transaction: all are saved or none. The result is an ordinary portfolio that can be traded further.
- README: current test counts, features and screenshots taken from the sample.

No schema change. **Not in this phase:** deleting or resetting portfolios, choosing among samples, a guided tour, a public demo account.

## Trades

| Date | Order | Why it is there |
| --- | --- | --- |
| 2024-01-02 | Buy 150 AEGIDX | An index holding |
| 2024-01-02 | Buy 120 NOVARA | Technology |
| 2024-02-05 | Buy 250 EMBERA | Energy |
| 2024-03-11 | Buy 120 VITARO | Health |
| 2024-06-03 | Buy 200 DECKLY | Sold later at a loss |
| 2024-09-16 | Sell 50 NOVARA | A partial sale with a profit |
| 2024-09-16 | Buy 150 LOAFLY | Consumer staples |
| 2025-01-13 | Buy 110 LEDGRA | Finance, the largest holding |
| 2025-04-14 | Sell 200 DECKLY | Selling after a fall |

The sample trails the index, and that is deliberate. A sample tuned to beat the market would suggest the wrong lesson.

## Acceptance criteria

Fixed before implementation from an independent Python prototype, valued on 2025-12-31:

| Cash | Holdings | Total value | Realized P/L | Total P/L | Fees | Slippage |
| --- | --- | --- | --- | --- | --- | --- |
| 27,619.90 | 95,866.50 | 123,486.40 | 1,134.16 | 23,486.40 | 9.00 | 50.40 |

1. The endpoint reproduces the table exactly and reconciliation reports `CONSISTENT`.
2. If any trade fails, no portfolio, order or ledger entry remains.
3. The endpoint requires a session, and the portfolio belongs only to its creator.
4. In the browser, the performance page and every Risk Lab section show results, with nothing unavailable, on desktop and mobile.
