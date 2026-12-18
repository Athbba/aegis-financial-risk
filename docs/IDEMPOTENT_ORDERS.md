# How AEGIS prevents duplicate trades

[← Back to README](../README.md)

## The problem

You click **Buy 10 ALTA**. The request reaches the server, the trade is saved in the database, and then the connection drops before the response gets back to you. Your screen shows an error.

Did the trade happen? You can't tell. If you click **Buy** again, you might own 20 shares instead of 10. If you don't, you might own none.

This is a classic problem in payment and trading systems: **a failed response doesn't mean the action failed.** Retrying blindly can charge twice, and not retrying can lose the order.

## The solution: one key per order, reused on every retry

An **idempotency key** is a random ID that the client creates once for each order. Sending the same order with the same key any number of times has the same effect as sending it once.

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant B as Browser (React)
    participant S as Session storage
    participant A as API (Spring Boot)
    participant D as PostgreSQL

    U->>B: Click "Simulate buy"
    B->>B: Create key = random UUID
    B->>S: Save {key, order} before sending
    B->>A: POST /orders + Idempotency-Key
    A->>D: Lock portfolio row, look up key: none
    A->>D: Save trade + cash ledger + audit event, commit
    A--xB: Response lost (network failure)
    B->>U: "Confirmation is uncertain. Retry the saved order."

    Note over U,B: User refreshes the page, or the server restarts

    B->>S: Load saved {key, order}
    B->>A: GET /orders/by-key/{key}
    A->>D: Find trade by key: found
    A-->>B: Original trade
    B->>S: Clear saved order
    B->>U: "Recovered confirmation: Bought 10 ALTA"

    Note over B,A: If the lookup finds nothing, "Retry saved order" sends the same key again.<br/>The server either executes it for the first time or returns the original trade.
```

### What each part does

**Browser**: [`frontend/src/TradeTicket.tsx`](../frontend/src/TradeTicket.tsx) and [`frontend/src/pendingOrder.ts`](../frontend/src/pendingOrder.ts)
- Creates a new key with `crypto.randomUUID()` and saves the key and order to session storage **before** sending, so a refresh can't lose it.
- While an order is unconfirmed, the form is locked. **Retry saved order** always resends the exact saved order with the original key. It never makes a new key.
- When the page loads with a saved order, it first asks the server whether that key already went through (`GET /orders/by-key/{key}`).
- The saved order is cleared only when the outcome is certain: a confirmed trade, or a definite rejection such as "insufficient cash" (HTTP 400/422). Network errors, server errors, rate limits and expired sessions keep it, because the trade might still have happened.

**API**: [`TradingService.java`](../backend/src/main/java/com/aegis/trading/TradingService.java)
- Locks the portfolio's database row first (`SELECT … FOR UPDATE`), then looks up the key. Two identical requests arriving at the same moment are processed one after the other, so the second one sees the first one's trade.
- Same key and same order → returns the original trade without executing again.
- Same key but a **different** order (e.g. a different quantity) → rejected with `IDEMPOTENCY_CONFLICT`, because reusing a key for something else is a client bug.

**Database**: [`V1__core.sql`](../backend/src/main/resources/db/migration/V1__core.sql)
- `UNIQUE(portfolio_id, idempotency_key)` is the last line of defense: even if the application logic had a bug, PostgreSQL would refuse a second trade with the same key.
- The trade, its cash movement and its audit event are written in one transaction, so a trade can't exist without its matching cash record.

## How it's tested

| Test | What it proves |
| --- | --- |
| [`recovery.spec.ts`](../frontend/e2e/recovery.spec.ts) (Playwright, full stack) | 1. The first request never reaches the server: the order is kept, survives a refresh, and nothing is saved. 2. The retry is saved by PostgreSQL but its response is dropped. 3. The page is refreshed and the backend container is restarted. 4. The browser recovers the confirmation. The test checks there is **exactly 1 trade**, 2 cash ledger entries and 2 audit events, and that every attempt used the same key. |
| `duplicateOrderReturnsOriginalAndDifferentPayloadConflicts` in [`PlatformIntegrationTest.java`](../backend/src/test/java/com/aegis/PlatformIntegrationTest.java) | Sending the same order twice returns the same trade ID and charges cash once; the same key with a different quantity is rejected. |
| `concurrentDuplicateExecutesExactlyOnce` (same file) | Identical requests sent at the same time against real PostgreSQL produce one trade. |
| `datesCannotTravelBackwardsButIdempotentReplayCan` (same file) | Replaying an older order still returns its original result, even after newer trades exist. |

Run the browser test against the running Docker Compose stack (it restarts the backend):

```bash
AEGIS_E2E_RESTART_BACKEND=true npm --prefix frontend run test:e2e -- recovery.spec.ts
```

## Limits

- The saved order lives in **this browser tab's** session storage. If you close the tab or clear storage while an order is uncertain, check the transaction history before ordering again.
- Keys are unique **per portfolio**, not globally.
- This covers one server instance with one database, which is how AEGIS runs. Several API instances would still be safe because the lock and the unique constraint are in PostgreSQL, but that setup isn't tested here.
