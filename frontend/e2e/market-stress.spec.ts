import { test, expect } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import type { MarketStress } from "../src/riskTypes";
const percent = (v: string) => `${Number(v).toFixed(2)}%`;
const usd = (v: string) =>
  Number(v).toLocaleString("en-US", { style: "currency", currency: "USD" });

test("a market move reaches each holding by its own sensitivity", async ({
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
    .fill(`market-stress-${testInfo.project.name}-${Date.now()}@example.test`);
  await page
    .getByLabel("Password", { exact: true })
    .fill("phase-eight-test-password");
  await page
    .getByRole("button", { name: "Create account", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Create your first portfolio" })
    .click();
  await page.getByLabel("Portfolio name").fill("Market stress");
  await page.getByLabel("Initial simulated cash (USD)").fill("10000");
  await page
    .getByRole("button", { name: "Create portfolio", exact: true })
    .click();
  await page.getByRole("button", { name: "Risk Lab", exact: true }).click();
  const lab = page.getByRole("region", { name: "Risk Lab", exact: true });
  const stress = lab.getByRole("region", { name: "Stress-test laboratory" });
  const open = async () => {
    const button = stress.getByRole("button", {
      name: "Market move",
      exact: true,
    });
    await button.focus();
    await button.press("Enter");
    await expect(button).toHaveAttribute("aria-pressed", "true");
  };

  await open();
  await expect(page.getByTestId("market-value")).toHaveText("$10,000.00");
  await expect(stress.getByText(/Cash-only portfolio/)).toBeVisible();

  await page.getByLabel("Execution date").fill("2023-01-03");
  for (const symbol of ["NOVARA", "FLUXIA", "ALTA"]) {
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
  const url = `/api/portfolios/${list.items[0].id}/risk/market-stress`;
  const load = async (query: string) =>
    (await (await page.request.get(`${url}?${query}`)).json()) as MarketStress;
  const expected = await load("movePercent=-10");

  // The original stress lab is still the default.
  await expect(
    stress.getByRole("button", { name: "Same shock for everything" }),
  ).toHaveAttribute("aria-pressed", "true");
  await expect(page.getByTestId("stress-value")).toBeVisible();
  await open();
  await expect(page.getByTestId("market-value")).toHaveText(
    usd(expected.linked!.stressedValue),
  );
  await expect(page.getByTestId("market-change")).toContainText(
    percent(expected.linked!.gainLossPercent!),
  );
  await expect(page.getByTestId("market-change")).toContainText(
    percent(expected.sameShock!.gainLossPercent!),
  );

  const table = stress.getByRole("table", {
    name: "Market sensitivity by holding",
  });
  for (const [i, asset] of expected.assets.entries()) {
    const row = table.getByRole("row").filter({ hasText: asset.symbol });
    await expect(row).toContainText(
      `${Number(asset.sensitivity).toFixed(2)} ± ${Number(asset.marginOfError).toFixed(2)}`,
    );
    await expect(row).toContainText(
      percent(expected.linked!.assets[i].shockPercent),
    );
  }
  await expect(
    table.getByRole("row").filter({ hasText: "Portfolio, with cash" }),
  ).toContainText(usd(expected.linked!.gainLoss));
  await expect(
    stress.getByText(/No clear link to the market: ALTA\./),
  ).toBeVisible();

  const replays = stress.getByRole("table", { name: "Past market falls" });
  expect(expected.replays).toHaveLength(3);
  for (const replay of expected.replays) {
    const row = replays.getByRole("row").filter({ hasText: replay.name });
    await expect(row).toContainText(percent(replay.marketPercent));
    await expect(row).toContainText(percent(replay.actual.gainLossPercent!));
    await expect(row).toContainText(percent(replay.estimated.gainLossPercent!));
  }

  // Actual and estimated must be comparable without scrolling, also on a phone.
  expect(
    await stress
      .getByRole("group", { name: "Past market falls, scrollable" })
      .evaluate((e) => e.scrollWidth <= e.clientWidth),
  ).toBe(true);

  // The slider works by keyboard and the result follows it.
  const slider = stress.getByRole("slider", { name: "Market move" });
  await slider.focus();
  await slider.press("End");
  await expect(page.getByTestId("market-value")).toHaveText(
    usd((await load("movePercent=50")).linked!.stressedValue),
  );
  await stress.getByRole("button", { name: "Market crash -30%" }).click();
  await expect(page.getByTestId("market-value")).toHaveText(
    usd((await load("movePercent=-30")).linked!.stressedValue),
  );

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
  await stress.screenshot({ path: testInfo.outputPath("phase8-stress.png") });

  // An outage affects only this panel and can be retried.
  const route = "**/risk/market-stress?*";
  await page.route(route, (r) =>
    r.fulfill({
      status: 503,
      contentType: "application/problem+json",
      body: JSON.stringify({ code: "TEST_OUTAGE", detail: "Stress outage." }),
    }),
  );
  await stress.getByRole("button", { name: "Market dip -10%" }).click();
  await expect(stress.getByRole("alert")).toContainText("Stress outage");
  await page.unroute(route);
  await stress.getByRole("button", { name: "Retry market stress" }).click();
  await expect(page.getByTestId("market-value")).toHaveText(
    usd(expected.linked!.stressedValue),
  );

  // Before the first scripted fall there is nothing to replay.
  await lab
    .getByLabel("Risk valuation date", { exact: true })
    .fill("2023-02-01");
  await lab.getByRole("button", { name: "Analyze risk", exact: true }).click();
  await expect(page.getByTestId("stress-value")).toBeVisible();
  await open();
  await expect(
    stress.getByText(/No scripted market fall had ended by 2023-02-01/),
  ).toBeVisible();
  expect(errors).toEqual([]);
});
