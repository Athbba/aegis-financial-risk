import { test, expect } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";

test("the sample portfolio fills every section in one click", async ({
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
    .fill(`sample-${testInfo.project.name}-${Date.now()}@example.test`);
  await page
    .getByLabel("Password", { exact: true })
    .fill("phase-eleven-test-password");
  await page
    .getByRole("button", { name: "Create account", exact: true })
    .click();
  const button = page.getByRole("button", { name: "Try a sample portfolio" });
  await expect(button).toBeVisible();
  await page
    .locator(".empty-state")
    .screenshot({ path: testInfo.outputPath("phase11-empty.png") });

  // A failure is reported and the button stays usable.
  const route = "**/api/portfolios/sample";
  await page.route(route, (r) =>
    r.fulfill({
      status: 503,
      contentType: "application/problem+json",
      body: JSON.stringify({ code: "TEST_OUTAGE", detail: "Sample outage." }),
    }),
  );
  await button.click();
  await expect(page.getByRole("alert")).toContainText("Sample outage");
  await page.unroute(route);
  await button.focus();
  await button.press("Enter");

  await expect(page.getByTestId("total-value")).toHaveText("$123,486.40");
  await expect(page.getByTestId("realized-pnl")).toHaveText("$1,134.16");
  await expect(page.getByTestId("total-costs")).toHaveText("$59.40");
  await expect(page.getByTestId("benchmark-difference")).toBeVisible();
  await page
    .getByRole("button", { name: "Compare since my first trade" })
    .or(page.getByRole("button", { name: "All dates", exact: true }))
    .first()
    .click();
  await expect(page.getByTestId("tracking-error")).toContainText("% a year");
  const main = page.locator("#main");
  const complete = async () => {
    await expect(
      main.getByText(/^(Loading|Comparing|Analy[sz]ing)/),
    ).toHaveCount(0);
    expect(await main.innerText()).not.toMatch(/unavailable/i);
  };
  await complete();

  await page.getByRole("link", { name: "Risk Lab" }).click();
  await expect(
    page.getByRole("heading", { name: "Understand the exposure." }),
  ).toBeVisible();
  // Wait for each section's own result, not just its heading.
  for (const id of [
    "risk-annual-vol",
    "risk-es99",
    "risk-drawdown",
    "risk-diversification",
    "backtest-breaches",
    "stress-value",
  ])
    await expect(page.getByTestId(id)).toHaveText(/\d/);
  await expect(
    page.getByRole("table", { name: "Correlation matrix" }),
  ).toBeVisible();
  await complete();
  await page
    .getByRole("group", { name: "Stress type" })
    .getByRole("button", { name: /market/i })
    .click();
  await expect(page.getByTestId("market-value")).toHaveText(/\d/);
  await expect(
    page.getByRole("table", { name: "Past market falls" }),
  ).toBeVisible();
  await complete();
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  expect(errors).toEqual([]);
});
