# AEGIS

**A trading and portfolio risk simulator: buy and sell fictional stocks, see how your portfolio performs over time, and stress-test it against market crashes.**

[![Verify AEGIS](https://github.com/Athbba/aegis-financial-risk/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Athbba/aegis-financial-risk/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4-6DB33F)
![React + TypeScript](https://img.shields.io/badge/React-TypeScript-3178C6)
![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-336791)

> **Simulation only.** All 19 stocks, the index fund and their prices are fictional, generated from fixed seeds for 2022–2025. There is no brokerage connection, no real money and no investment advice.

![Performance page for the sample portfolio: total value, profit and loss, trading costs, value-over-time chart and allocation](docs/images/performance.png)

## What you can do

- **Start in one click.** Load a sample portfolio with nine trades, so every chart and risk measure has something to show.
- **Trade.** Start with simulated cash and buy or sell at the historical closing price for any weekday from 2022 to 2025.
- **Compare sectors.** Sixteen stocks in eight sectors share market and sector risk, so they fall together in a crash. An index fund tracks all 16, and three older stocks (ALTA, BRIM, COVE) move independently for contrast.
- **Track performance.** See your portfolio's value on any date, profit and loss (realized and unrealized), a value-over-time chart and your cash/asset split.
- **Measure risk.** The Risk Lab calculates volatility, Value at Risk (how much you could lose on a bad day, at 95% and 99% confidence) and your worst historical drop.
- **Find where risk comes from.** See how bad the worst days are on average, which holdings cause the risk, how they move together, and whether past Value at Risk estimates held up.
- **Test a market fall.** Pick a market move and each stock reacts by its own sensitivity, checked against how past falls really played out.
- **Compare with the market.** See whether you beat the index fund over the same dates, and how big a drop you took to do it.
- **Feel the cost of trading.** Choose a fee and slippage level for a portfolio and see profit before and after costs.
- **Stress-test.** Ask "what if prices fell 25%?" or shock a single asset, and compare scenarios side by side without touching your real records.

![Risk Lab for the sample portfolio: each holding’s share of money and of risk, and how the holdings move together](docs/images/risk-lab.png)

![Comparison with the index fund: both value lines, returns and worst drops](docs/images/benchmark.png)

## Engineering highlights

### A trade never goes through twice

If the network fails right after you click **Buy**, did the trade happen? Clicking again might buy twice. AEGIS solves this the way payment systems do:

1. Every order gets a unique **idempotency key** before it is sent.
2. The browser saves the pending order and key, so it survives a refresh.
3. On retry, the exact same order is sent with the **same key**. The database allows each key only once per portfolio, so the server returns the original result instead of executing again.

An automated browser test proves it: it drops the server's response *after* the trade is saved, refreshes the page, restarts the backend, retries, and checks that **exactly one** trade exists. [Full explanation with diagram →](docs/IDEMPOTENT_ORDERS.md)

### Money math that adds up

- Every amount of money (trades, cash, cost basis, profit and loss) uses exact decimal arithmetic (`BigDecimal`, not floating point), settled to the cent with documented rounding.
- **FIFO** cost basis: when you sell, the oldest shares are sold first, and every sale is linked to the purchases it came from.
- Trades and cash movements are **append-only**. Portfolio history is rebuilt from those records, so a past date never includes a later trade.
- Missing prices (weekends, gaps) are shown as "unavailable", never silently filled in or treated as zero.

### Security and reliability

- BCrypt passwords, HttpOnly session cookies, CSRF protection and checks that every request only touches your own portfolios.
- Rate limits on login and registration, request size limits and request IDs in logs for tracing problems.
- Hardened containers (non-root, read-only filesystem), database migrations with Flyway, and tested backup and restore scripts.
- Keyboard-accessible charts and tables, checked automatically with Axe on desktop and mobile.

### Tested

- **145 backend tests** (JUnit, including integration tests against a real PostgreSQL database with Testcontainers, no in-memory fakes).
- **24 Playwright browser tests** on desktop and mobile against the full running stack.
- GitHub Actions runs the backend tests, frontend build, formatting check and browser tests on every push.

Recorded results and how they were run: [TESTING.md](TESTING.md).

## Tech stack

| Layer | Technology |
| --- | --- |
| Backend | Java 21, Spring Boot 4, Spring Security, Spring Data JPA, Flyway |
| Database | PostgreSQL 17 |
| Frontend | React, TypeScript, Vite, Recharts |
| Testing | JUnit, Testcontainers, Playwright, Axe |
| Infrastructure | Docker Compose, Nginx, GitHub Actions |

## Run it locally

You need [Docker](https://docs.docker.com/get-docker/) with Compose v2.

**macOS / Linux / Git Bash**

```bash
git clone https://github.com/Athbba/aegis-financial-risk.git
cd aegis-financial-risk
cp .env.example .env          # then set DATABASE_PASSWORD in .env to any local password
docker compose up --build -d
```

**Windows PowerShell**

```powershell
git clone https://github.com/Athbba/aegis-financial-risk.git
cd aegis-financial-risk
Copy-Item .env.example .env   # then set DATABASE_PASSWORD in .env to any local password
docker compose up --build -d
```

Open **http://localhost:5173** and create an account. The first start loads the synthetic market data automatically.

### Try this

The quickest look: create an account and click **Try a sample portfolio**. It should be worth **$123,486.40** on 2025-12-31. Then open **Risk Lab**.

To check the money math by hand:

1. Create a portfolio called "Historical lens" with **$1,000** of simulated cash.
2. Buy **10 ALTA** on **2024-01-02**, then sell **4 ALTA** on **2024-01-03**.
3. Set the performance range to **2024-01-01 → 2024-01-08** and click **Apply dates**.
4. You should see a total value of **$997.52** and total P/L of **−$2.48**. Hover over the chart or use the arrow keys.
5. Open **Risk Lab**, pick **2025-12-31** and **2 years**, then try the **Severe selloff −25%** stress scenario.

Stop with `docker compose down` (your data is kept).

## Documentation

| Document | What's inside |
| --- | --- |
| [How duplicate trades are prevented](docs/IDEMPOTENT_ORDERS.md) | The retry problem, the solution and the test that proves it |
| [Recording the demo](docs/DEMO_RECORDING.md) | Make a captioned video of a lost confirmation, a restart and one trade |
| [Full project details](docs/PROJECT_DETAILS.md) | Every feature by phase, local development without Docker, reproduction steps |
| [Architecture](ARCHITECTURE.md) | Modules, transaction flow, authentication, deployment boundaries |
| [Financial assumptions](FINANCIAL_ASSUMPTIONS.md) | Rounding, FIFO formulas, synthetic data, missing prices |
| [Market data model](docs/PHASE6_PLAN.md) | How correlated fictional prices are generated, with target ranges |
| [Risk methodology](docs/PHASE3_RISK_SPEC.md) | Volatility, VaR and drawdown formulas with hand-calculated examples |
| [Risk analytics](docs/PHASE7_PLAN.md) | Expected Shortfall, risk contribution, correlation and VaR backtest formulas, with acceptance values |
| [Market-linked stress](docs/PHASE8_PLAN.md) | Market sensitivity and replay formulas, with acceptance values |
| [Benchmark comparison](docs/PHASE9_PLAN.md) | Index comparison and tracking error formulas, with acceptance values |
| [Fees and slippage](docs/PHASE10_PLAN.md) | Settlement rules, rounding, rollback and acceptance values for trading costs |
| [Sample portfolio](docs/PHASE11_PLAN.md) | The nine trades, why each is there, and the expected values |
| [API](API.md) | Endpoints, session/CSRF flow and retry rules |
| [Data model](DATA_MODEL.md) | Tables, constraints and indexes |
| [Decisions](DECISIONS.md) | Important design choices and the alternatives considered |
| [Testing](TESTING.md) | Commands, recorded results and limits |
| [Security](docs/PHASE5_SECURITY.md) and [operations](docs/PHASE4_OPERATIONS.md) | Security review, backups, restores and monitoring |
| [Progress](PROGRESS.md) | What is built and what isn't |

## Limitations

AEGIS is an educational project, not a production financial system. It has no real market data, currencies other than USD, taxes or dividends. Its risk measures are simplified, standard textbook methods. The deployment setup has been rehearsed locally only, not launched publicly. See [PROGRESS.md](PROGRESS.md) for what is not implemented.

## About this project

Development is AI-assisted: I set the direction, requirements and standards, and review the results; much of the code is written with Claude Code working under that direction. [DECISIONS.md](DECISIONS.md) explains the main design choices.

## License

[MIT](LICENSE)
