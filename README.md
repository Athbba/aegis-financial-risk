# AEGIS

A trading simulator where you can buy fictional stocks, track gains and losses, and see which holdings would hurt most in a market crash. The prices cover 2022–2025 and come from a repeatable simulation. No real trades or brokerage accounts are involved.

![Portfolio value, trading costs and allocation in AEGIS](docs/images/performance.png)

## Try it locally

You'll need Docker with Compose v2.

```sh
git clone https://github.com/Athbba/aegis-financial-risk.git
cd aegis-financial-risk
cp .env.example .env
```

In PowerShell, you can use `Copy-Item .env.example .env` for the last step. Set `DATABASE_PASSWORD` in `.env` to a local password, then run `docker compose up --build -d`.

Open [localhost:5173](http://localhost:5173), create an account and select **Try a sample portfolio**. In **Risk Lab**, compare each holding's share of the portfolio with its share of the risk. Then try **Severe selloff −25%** to see how the holdings respond.

To stop the app and keep the data, run `docker compose down`.

## What happens if a trade goes through but the confirmation never arrives?

Say you buy 10 shares and lose your connection just as the server saves the order. Retrying with a new order could leave you with 20 shares.

The React client [saves the order and its key](frontend/src/pendingOrder.ts) before sending it. After a refresh, it looks up that key. If you retry, the [Spring Boot service](backend/src/main/java/com/aegis/trading/TradingService.java) checks the key while holding a lock on the portfolio. It returns the original trade if the details match and rejects a changed quantity. PostgreSQL also enforces a unique key per portfolio.

The [Playwright test](frontend/e2e/recovery.spec.ts) drops the confirmation and checks that only one trade exists after recovery. It can also restart the backend mid-test. The [sequence diagram and test commands](docs/IDEMPOTENT_ORDERS.md) walk through both failure cases.

## Project notes

- [Financial assumptions](FINANCIAL_ASSUMPTIONS.md) covers rounding, FIFO accounting and missing prices.
- [Risk calculations](docs/PHASE3_RISK_SPEC.md) includes worked examples for volatility, value at risk and drawdown.
- [Technical overview](docs/PROJECT_DETAILS.md) covers the implementation by phase. See also [architecture](ARCHITECTURE.md), [API](API.md) and [test results](TESTING.md).

I set the simulator's requirements and reviewed the implementation. Claude Code wrote much of the code.
