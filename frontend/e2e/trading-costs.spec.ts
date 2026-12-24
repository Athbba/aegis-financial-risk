import { test, expect } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import type { Execution, Page as Paged } from "../src/api";
import type { Performance } from "../src/analyticsTypes";
const money = (v: string) =>
  new Intl.NumberFormat("en-US", { style: "currency", currency: "USD" }).format(
    Number(v),
  );

test("trading costs are chosen, previewed, charged and summarised", async ({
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
    .fill(`costs-${testInfo.project.name}-${Date.now()}@example.test`);
  await page
    .getByLabel("Password", { exact: true })
    .fill("phase-ten-test-password");
  await page
    .getByRole("button", { name: "Create account", exact: true })
    .click();
  const create = async (name: string, level: string) => {
    await page.getByLabel("Portfolio name").fill(name);
    await page.getByLabel("Initial simulated cash (USD)").fill("10000");
    await page.getByLabel("Trading costs", { exact: true }).selectOption(level);
    await page
      .getByRole("button", { name: "Create portfolio", exact: true })
      .click();
  };
  await page
    .getByRole("button", { name: "Create your first portfolio" })
    .click();
  // Free trades stay the default.
  await expect(page.getByLabel("Trading costs", { exact: true })).toHaveValue(
    "NONE",
  );
  const form = page.locator(".create-panel");
  await form.screenshot({ path: testInfo.outputPath("phase10-create.png") });
  await create("Free", "NONE");
  await expect(
    page.getByText("This portfolio has no trading costs."),
  ).toBeVisible();
  await expect(page.getByLabel("Order cost preview")).toHaveCount(0);
  await expect(page.getByTestId("total-value")).toBeVisible();
  await expect(page.getByTestId("total-costs")).toHaveCount(0);

  await page.getByRole("button", { name: "+ New portfolio" }).click();
  await create("Costly", "HIGH");
  const preview = page.getByLabel("Order cost preview");
  await expect(preview).toBeVisible();
  await page.getByLabel("Execution date").fill("2024-01-02");
  await page.getByLabel("Fictional asset").selectOption("NOVARA");
  const list = await (await page.request.get("/api/portfolios")).json();
  const id = list.items.find((p: { name: string }) => p.name === "Costly").id;
  const orders = async () =>
    (await (
      await page.request.get(`/api/portfolios/${id}/orders`)
    ).json()) as Paged<Execution>;
  const total = page.getByTestId("order-total");

  // Awkward quantities: the preview must equal the settled amount to the cent.
  let count = 0;
  for (const [side, quantity] of [
    ["Buy", "7.123457"],
    ["Buy", "0.333333"],
    ["Sell", "2.000001"],
    ["Sell", "0.01"],
  ]) {
    await page.getByRole("button", { name: side, exact: true }).click();
    await page.getByLabel("Quantity", { exact: true }).fill(quantity);
    await expect(total).not.toHaveText("—");
    const expected = await total.innerText();
    if (count === 0)
      await page
        .locator(".ticket")
        .screenshot({ path: testInfo.outputPath("phase10-ticket.png") });
    await page
      .getByRole("button", {
        name: `Simulate ${side.toLowerCase()}`,
        exact: true,
      })
      .click();
    await expect(
      page.getByRole("status").filter({ hasText: `${quantity} NOVARA` }),
    ).toContainText("in costs");
    const settled = await orders();
    expect(settled.total).toBe(++count);
    expect(money(settled.items[0].grossAmount)).toBe(expected);
  }
  // An unusable quantity has no preview rather than a wrong one.
  await page.getByLabel("Quantity", { exact: true }).fill("");
  await expect(total).toHaveText("—");

  const row = page
    .getByRole("row")
    .filter({ hasText: "NOVARA" })
    .filter({ hasText: "Includes $5.00 fee" })
    .first();
  await expect(row).toContainText("Listed");
  const performance = (await (
    await page.request.get(
      `/api/portfolios/${id}/performance?from=2025-10-03&to=2025-12-31`,
    )
  ).json()) as Performance;
  await expect(page.getByTestId("total-costs")).toHaveText(
    money(performance.costs.total),
  );
  await expect(page.getByTestId("pnl-before")).toHaveText(
    money(performance.costs.pnlBeforeCosts!),
  );
  await expect(page.getByTestId("pnl-after")).toHaveText(
    money(performance.summary.totalPnl!),
  );
  expect(performance.costs.trades).toBe(4);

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
  await page
    .getByRole("region", { name: "Trading cost summary" })
    .screenshot({ path: testInfo.outputPath("phase10-summary.png") });
  expect(errors).toEqual([]);
});
