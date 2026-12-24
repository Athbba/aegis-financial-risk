import { test, expect } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import type { Benchmark } from "../src/analyticsTypes";
const signed = (v: string) =>
  `${Number(v) > 0 ? "+" : ""}${Number(v).toFixed(2)}`;

test("a portfolio is compared with the same money in the index", async ({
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
    .fill(`benchmark-${testInfo.project.name}-${Date.now()}@example.test`);
  await page
    .getByLabel("Password", { exact: true })
    .fill("phase-nine-test-password");
  await page
    .getByRole("button", { name: "Create account", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Create your first portfolio" })
    .click();
  await page.getByLabel("Portfolio name").fill("Benchmark");
  await page.getByLabel("Initial simulated cash (USD)").fill("10000");
  await page
    .getByRole("button", { name: "Create portfolio", exact: true })
    .click();
  const panel = page.getByRole("region", { name: "Benchmark comparison" });
  await expect(panel.getByText(/hasn’t traded yet/)).toBeVisible();
  await expect(page.getByTestId("benchmark-difference")).toBeVisible();

  await page.getByLabel("Execution date").fill("2024-01-02");
  for (const [symbol, quantity] of [
    ["NOVARA", "20"],
    ["GRIDUM", "40"],
  ]) {
    await page.getByLabel("Fictional asset").selectOption(symbol);
    await page.getByLabel("Quantity", { exact: true }).fill(quantity);
    await page
      .getByRole("button", { name: "Simulate buy", exact: true })
      .click();
    await expect(
      page
        .getByRole("status")
        .filter({ hasText: `Bought ${quantity} ${symbol}` }),
    ).toBeVisible();
  }
  const list = await (await page.request.get("/api/portfolios")).json();
  const load = async (from: string, to = "2025-12-31") =>
    (await (
      await page.request.get(
        `/api/portfolios/${list.items[0].id}/benchmark?from=${from}&to=${to}`,
      )
    ).json()) as Benchmark;
  const shows = async (expected: Benchmark) => {
    const c = expected.comparison;
    await expect(page.getByTestId("benchmark-difference")).toHaveText(
      `${signed(c.differencePoints!)} points`,
    );
    const rows = panel.getByRole("row");
    await expect(rows.filter({ hasText: "Your portfolio" })).toContainText(
      `${signed(c.portfolioReturnPercent!)}%`,
    );
    await expect(rows.filter({ hasText: "Your portfolio" })).toContainText(
      `-${Number(c.portfolioDrop!.percent).toFixed(2)}%`,
    );
    await expect(rows.filter({ hasText: "AEGIDX index fund" })).toContainText(
      `${signed(c.benchmarkReturnPercent!)}%`,
    );
    await expect(page.getByTestId("tracking-error")).toHaveText(
      `${Number(c.trackingErrorPercent).toFixed(2)}% a year`,
    );
  };

  // The whole simulation includes two years of idle cash; the shortcut drops it.
  await page.getByRole("button", { name: "All dates", exact: true }).click();
  await shows(await load("2022-01-03"));
  const since = panel.getByRole("button", {
    name: "Compare since my first trade",
  });
  await since.focus();
  await since.press("Enter");
  await expect(page.getByLabel("Performance start date")).toHaveValue(
    "2024-01-02",
  );
  await shows(await load("2024-01-02"));
  await expect(since).toHaveCount(0);
  await expect(
    panel.getByRole("figure", {
      name: "Portfolio value compared with the index",
    }),
  ).toBeVisible();

  // Return and worst drop belong side by side, also on a phone.
  expect(
    await panel
      .getByRole("region", { name: "Returns and worst drops table" })
      .evaluate((e) => e.scrollWidth <= e.clientWidth),
  ).toBe(true);

  const term = panel.getByRole("button", { name: "Explain Tracking error" });
  await term.focus();
  const tip = await panel.getByRole("tooltip").boundingBox();
  expect(tip!.x).toBeGreaterThanOrEqual(0);
  expect(tip!.x + tip!.width).toBeLessThanOrEqual(page.viewportSize()!.width);
  await term.blur();
  expect(
    (
      await new AxeBuilder({ page })
        .include(".benchmark-panel")
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await panel.screenshot({ path: testInfo.outputPath("phase9.png") });

  // A single close cannot be compared.
  const dates = async (from: string, to: string) => {
    await page.getByLabel("Performance start date").fill(from);
    await page.getByLabel("Valuation / end date").fill(to);
    await page.getByRole("button", { name: "Apply dates" }).click();
  };
  await dates("2024-06-03", "2024-06-03");
  await expect(panel.getByText(/at least two weekday closes/)).toBeVisible();

  // An outage here leaves the rest of the page usable.
  const route = "**/api/portfolios/*/benchmark?*";
  await page.route(route, (r) =>
    r.fulfill({
      status: 503,
      contentType: "application/problem+json",
      body: JSON.stringify({ code: "TEST_OUTAGE", detail: "Index outage." }),
    }),
  );
  await dates("2024-06-03", "2024-06-14");
  await expect(panel.getByRole("alert")).toContainText("Index outage");
  await expect(page.getByTestId("total-value")).not.toHaveText("Unavailable");
  await page.unroute(route);
  await panel.getByRole("button", { name: "Retry comparison" }).click();
  await expect(page.getByTestId("tracking-error")).toContainText(
    "needs 30 daily returns; this range has 9",
  );
  expect(errors).toEqual([]);
});
