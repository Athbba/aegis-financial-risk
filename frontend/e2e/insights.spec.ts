import { test, expect } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import type { Backtest, RiskSummary } from "../src/riskTypes";
const percent = (v: string) => `${Number(v).toFixed(2)}%`;

test("Risk Lab explains tail losses, risk sources, correlation and the VaR backtest", async ({
  page,
}, testInfo) => {
  test.setTimeout(90000);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  await page.goto("/");
  await page
    .getByRole("button", { name: "Create an account", exact: true })
    .click();
  await page
    .getByLabel("Email address")
    .fill(`insights-${testInfo.project.name}-${Date.now()}@example.test`);
  await page
    .getByLabel("Password", { exact: true })
    .fill("phase-seven-test-password");
  await page
    .getByRole("button", { name: "Create account", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Create your first portfolio" })
    .click();
  await page.getByLabel("Portfolio name").fill("Risk insights");
  await page.getByLabel("Initial simulated cash (USD)").fill("10000");
  await page
    .getByRole("button", { name: "Create portfolio", exact: true })
    .click();
  await page.getByRole("button", { name: "Risk Lab", exact: true }).click();
  const lab = page.getByRole("region", { name: "Risk Lab", exact: true });
  const backtest = lab.getByRole("region", { name: "VaR backtest" });
  await expect(page.getByTestId("risk-es99")).toHaveText("$0.00");
  await expect(lab.getByText(/Risk contribution unavailable/)).toBeVisible();
  await expect(lab.getByText(/Correlation unavailable/)).toBeVisible();
  await expect(backtest.getByText(/Backtest unavailable/)).toBeVisible();

  await page.getByLabel("Execution date").fill("2024-01-02");
  for (const symbol of ["NOVARA", "GRIDUM", "EMBERA", "FLUXIA"]) {
    await page.getByLabel("Fictional asset").selectOption(symbol);
    await page.getByLabel("Quantity", { exact: true }).fill("15");
    await page
      .getByRole("button", { name: "Simulate buy", exact: true })
      .click();
    await expect(
      page.getByRole("status").filter({ hasText: `Bought 15 ${symbol}` }),
    ).toBeVisible();
  }
  const list = await (await page.request.get("/api/portfolios")).json();
  const base = `/api/portfolios/${list.items[0].id}/risk`;
  const { analysis } = (await (
    await page.request.get(`${base}/summary`)
  ).json()) as RiskSummary;
  const check = (await (
    await page.request.get(`${base}/backtest`)
  ).json()) as Backtest;

  for (const [id, value] of [
    ["risk-es95", analysis.expectedShortfall95],
    ["risk-es99", analysis.expectedShortfall99],
  ] as const)
    await expect(page.getByTestId(id)).toHaveText(
      Number(value.usd).toLocaleString("en-US", {
        style: "currency",
        currency: "USD",
      }),
    );
  expect(Number(analysis.expectedShortfall95.usd)).toBeGreaterThanOrEqual(
    Number(analysis.var95.usd),
  );

  // Six equal cards with nothing cut off, whatever the column count.
  const cards = await lab.locator(".risk-metrics .metric").evaluateAll((all) =>
    all.map((card) => ({
      width: Math.round(card.getBoundingClientRect().width),
      clipped: card.scrollWidth > card.clientWidth,
    })),
  );
  expect(cards).toHaveLength(6);
  expect(cards.filter((c) => c.clipped)).toEqual([]);
  const widths = cards.map((c) => c.width);
  expect(Math.max(...widths) - Math.min(...widths)).toBeLessThanOrEqual(1);

  await expect(
    lab.getByRole("figure", {
      name: "Share of money compared with share of risk",
    }),
  ).toBeVisible();
  const shares = lab.getByRole("table", {
    name: "Money share and risk share by holding",
  });
  for (const asset of analysis.contributions.assets) {
    const row = shares.getByRole("row").filter({ hasText: asset.symbol });
    await expect(row).toContainText(percent(asset.weightPercent));
    await expect(row).toContainText(percent(asset.riskPercent));
  }
  await expect(page.getByTestId("risk-diversification")).toHaveText(
    percent(analysis.contributions.diversificationPercent!),
  );

  const { symbols, values } = analysis.correlation;
  const matrix = lab.getByRole("table", { name: "Correlation matrix" });
  for (const i of symbols.keys())
    await expect(
      matrix
        .getByRole("row")
        .nth(i + 1)
        .getByRole("cell"),
    ).toHaveText(values[i].map((v) => Number(v).toFixed(2)));
  expect(symbols).toEqual(["EMBERA", "FLUXIA", "GRIDUM", "NOVARA"]);

  const verdict = {
    CONSISTENT: "Consistent",
    TOO_MANY: "Too many",
    TOO_FEW: "Too few",
  };
  for (const result of check.results) {
    const button = backtest.getByRole("button", {
      name: `${result.confidence}% VaR`,
      exact: true,
    });
    await button.focus();
    await button.press("Enter");
    await expect(button).toHaveAttribute("aria-pressed", "true");
    await expect(page.getByTestId("backtest-breaches")).toHaveText(
      `${result.breaches} breaches in ${result.tested} days`,
    );
    await expect(page.getByTestId("backtest-verdict")).toContainText(
      verdict[result.verdict!],
    );
    await expect(
      backtest.getByRole("figure", {
        name: `Daily returns against the ${result.confidence}% VaR estimate`,
      }),
    ).toBeVisible();
  }
  await backtest.getByText(/List all/).click();
  await expect(
    backtest.getByRole("table", { name: "VaR breaches" }).getByRole("row"),
  ).toHaveCount(Math.min(20, check.results[1].breaches!) + 1);

  expect(
    (
      await new AxeBuilder({ page })
        .include("#risk-lab")
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: testInfo.outputPath("phase7-risk.png"),
    fullPage: true,
  });

  // An outage in the backtest leaves the rest of the Risk Lab usable.
  const route = "**/api/portfolios/*/risk/backtest?*";
  await page.route(route, (r) =>
    r.fulfill({
      status: 503,
      contentType: "application/problem+json",
      body: JSON.stringify({ code: "TEST_OUTAGE", detail: "Backtest outage." }),
    }),
  );
  await lab
    .getByLabel("Risk valuation date", { exact: true })
    .fill("2024-06-03");
  await lab.getByRole("button", { name: "Analyze risk", exact: true }).click();
  await expect(backtest.getByRole("alert")).toContainText("Backtest outage");
  await expect(page.getByTestId("risk-es95")).not.toHaveText("Unavailable");
  await page.unroute(route);
  await backtest.getByRole("button", { name: "Retry VaR backtest" }).click();
  await expect(page.getByTestId("backtest-breaches")).toBeVisible();
  // 99% needs 750 returns, which June 2024 does not have.
  await backtest.getByRole("button", { name: "99% VaR", exact: true }).click();
  await expect(backtest.getByText(/\/750 required/)).toBeVisible();
  expect(errors).toEqual([]);
});
