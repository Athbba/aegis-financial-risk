import { test, expect, type Page } from "@playwright/test";
import { execFile } from "node:child_process";
import path from "node:path";
import { promisify } from "node:util";
import {
  caption,
  clearOverlay,
  hold,
  spotlight,
  title,
  unspotlight,
} from "./stage";

// Recorded walkthrough of a lost trade confirmation. What the captions claim is asserted,
// and the named video is only saved when every assertion passes. See docs/DEMO_RECORDING.md.

const run = promisify(execFile);
const repoRoot = path.resolve(import.meta.dirname, "../..");
const video = path.resolve(
  import.meta.dirname,
  "../demo-output/aegis-duplicate-trade.webm",
);

async function restartBackend(page: Page) {
  await run("docker", ["compose", "restart", "-t", "15", "backend"], {
    cwd: repoRoot,
    timeout: 60_000,
  });
  await expect(async () => {
    const health = await page.request.get(
      "http://localhost:8080/actuator/health/readiness",
    );
    expect(health.ok()).toBe(true);
  }).toPass({ timeout: 60_000, intervals: [500] });
}

test.afterEach(async ({ page }, testInfo) => {
  await page.close();
  if (testInfo.status === "passed") await page.video()?.saveAs(video);
});

test("a lost confirmation never causes a duplicate trade", async ({ page }) => {
  const email = `demo-${Date.now()}@example.test`;
  const password = "demo-recording-password";
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));

  // The account and portfolio are created behind the opening card.
  await page.goto("/");
  await title(
    page,
    "Your connection drops right after you click Buy. Did the trade happen?",
    "Watch AEGIS lose the confirmation twice, restart its server, and still record exactly one trade.",
  );
  await page
    .getByRole("button", { name: "Create an account", exact: true })
    .click();
  await page.getByLabel("Email address").fill(email);
  await page.getByLabel("Password", { exact: true }).fill(password);
  await page
    .getByRole("button", { name: "Create account", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Create your first portfolio" })
    .click();
  await page.getByLabel("Portfolio name").fill("Demo portfolio");
  await page.getByLabel("Initial simulated cash (USD)").fill("10000");
  await page
    .getByRole("button", { name: "Create portfolio", exact: true })
    .click();
  await expect(page.getByTestId("total-value")).toHaveText("$10,000.00");
  const portfolios = await (await page.request.get("/api/portfolios")).json();
  const portfolio = `/api/portfolios/${portfolios.items[0].id}`;
  await hold(page, 2500);

  // Step 1: a normal order.
  const ticket = page.locator("section.ticket");
  await page.getByLabel("Execution date").fill("2024-01-02");
  await spotlight(ticket);
  await clearOverlay(page);
  await caption(
    page,
    1,
    "Buy 10 shares of ALTA",
    "The browser saves the order with a unique key before sending it.",
  );
  await page.getByLabel("Quantity", { exact: true }).fill("10");
  await hold(page, 3500);

  // Step 2: PostgreSQL commits, but the browser never receives the answer.
  const keys: string[] = [];
  const executions: string[] = [];
  const orders = "**/api/portfolios/*/orders";
  await page.route(orders, async (route) => {
    if (route.request().method() !== "POST") return route.continue();
    keys.push(route.request().headers()["idempotency-key"]);
    const response = await route.fetch();
    expect(response.status()).toBe(200);
    executions.push((await response.json()).id);
    await route.abort("failed");
  });
  await page.getByRole("button", { name: "Simulate buy", exact: true }).click();
  const uncertain = page
    .getByRole("alert")
    .filter({ hasText: "Confirmation is uncertain" });
  await expect(uncertain).toBeVisible();
  await unspotlight(ticket);
  await spotlight(uncertain);
  await caption(
    page,
    2,
    "The trade was saved, but the confirmation got lost",
    "The browser can't tell if it worked, so it locks the form instead of risking a second trade.",
  );
  await hold(page, 5500);

  // Step 3: a retry reuses the key, so the server replays the original trade.
  const retry = page.getByRole("button", {
    name: "Retry saved order",
    exact: true,
  });
  await unspotlight(uncertain);
  await spotlight(retry);
  await caption(
    page,
    3,
    "Retry sends the same order with the same key",
    `Key ${keys[0].slice(0, 8)}… is already used, so the server won't trade again. This reply gets lost too.`,
  );
  await hold(page, 3500);
  await retry.click();
  await expect.poll(() => keys.length).toBe(2);
  await expect(uncertain).toBeVisible();
  expect(keys[1]).toBe(keys[0]);
  expect(executions[1]).toBe(executions[0]);
  await hold(page, 2000);
  await page.unroute(orders);

  // Step 4: restart the backend, then recover after signing in again.
  await caption(
    page,
    4,
    "Now the server restarts",
    "Its memory is wiped and the user is signed out. The trade is safe in PostgreSQL.",
  );
  await restartBackend(page);
  await hold(page, 2000);
  await page.reload();
  await expect(page.getByLabel("Email address")).toBeVisible();
  await caption(
    page,
    4,
    "The user signs back in",
    "The browser still has the unfinished order and its key.",
  );
  await page.getByLabel("Email address").fill(email);
  await page.getByLabel("Password", { exact: true }).fill(password);
  await hold(page, 2500);
  await page.getByRole("button", { name: "Sign in", exact: true }).click();
  const recovered = page
    .getByRole("status")
    .filter({ hasText: "Recovered confirmation: Bought 10 ALTA" });
  await expect(recovered).toBeVisible();
  await expect(page.getByTestId("total-value")).toBeVisible();
  await hold(page, 1000); // Let the charts above the form finish loading before scrolling.
  await spotlight(recovered);
  await caption(
    page,
    4,
    "AEGIS finds the original trade by its key",
    "The confirmation is recovered and the form unlocks. Nothing was bought again.",
  );
  await hold(page, 5000);
  await unspotlight(recovered);

  // Step 5: proof from both the API and the page.
  const recorded = await (await page.request.get(`${portfolio}/orders`)).json();
  expect(recorded.total).toBe(1);
  expect(recorded.items[0].id).toBe(executions[0]);
  expect(recorded.items[0].idempotencyKey).toBe(keys[0]);
  const ledger = await (await page.request.get(`${portfolio}/ledger`)).json();
  expect(ledger.total).toBe(2); // Initial funding and one purchase.
  const detail = await (await page.request.get(portfolio)).json();
  expect(detail.portfolio.cash).toBe("9553.91");
  const history = page.locator("section.history");
  await expect(history.locator("tbody tr")).toHaveCount(1);
  await spotlight(history);
  await caption(
    page,
    5,
    "Proof: exactly one trade",
    "Sent twice with one key. Recorded once. Cash charged once: $10,000.00 to $9,553.91.",
  );
  await hold(page, 6000);

  await title(
    page,
    "Two lost replies. One server restart. One trade.",
    "Java · Spring Boot · PostgreSQL · React · TypeScript\ngithub.com/Athbba/aegis-financial-risk",
  );
  await hold(page, 4500);
  expect(errors).toEqual([]);
});
