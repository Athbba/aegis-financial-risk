# Recording the duplicate-trade demo

[← Back to README](../README.md)

This makes a captioned video, about a minute long, of the running application:

1. A user buys 10 ALTA.
2. PostgreSQL saves the trade, but the browser never gets the confirmation.
3. The user retries with the same key, and that reply is lost too.
4. The backend restarts, the user signs in again, and the original trade is recovered.
5. The history shows exactly one trade.

The script checks each result as it goes and saves the video only if every check passes. The lost replies are simulated by the browser test; the trade, the restart and the recovery are real. How the protection works: [IDEMPOTENT_ORDERS.md](IDEMPOTENT_ORDERS.md).

## On GitHub (no Docker needed)

1. Open **Actions → Record demo video → Run workflow**. The workflow must be on `main` first.
2. When it finishes, download **aegis-duplicate-trade-demo** from the run page. It contains an MP4.

## On your computer

With the Docker Compose stack running:

```bash
cd frontend
npm ci
npx playwright install chromium
npm run demo:record
```

The video is saved to `frontend/demo-output/aegis-duplicate-trade.webm`, which Git ignores. Recording restarts the backend container and adds a throwaway account to your local database.

Recording is separate from the normal tests: `npm run test:e2e` and the CI checks never run it.
