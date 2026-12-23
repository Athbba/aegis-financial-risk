import { test, expect } from "@playwright/test";

test("asset picker groups both datasets and trades sector stocks and the index fund", async ({
  page,
}, testInfo) => {
  await page.goto("/");
  await page
    .getByRole("button", { name: "Create an account", exact: true })
    .click();
  await page
    .getByLabel("Email address")
    .fill(`market-${testInfo.project.name}-${Date.now()}@example.test`);
  await page
    .getByLabel("Password", { exact: true })
    .fill("market-data-test-password");
  await page
    .getByRole("button", { name: "Create account", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Create your first portfolio" })
    .click();
  await page.getByLabel("Portfolio name").fill("Sector mix");
  await page.getByLabel("Initial simulated cash (USD)").fill("100000");
  await page
    .getByRole("button", { name: "Create portfolio", exact: true })
    .click();

  const picker = page.getByLabel("Fictional asset");
  await expect(picker.locator("optgroup")).toHaveCount(10);
  await expect(picker.locator("option")).toHaveCount(20);
  await expect(picker).toHaveValue("ALTA");
  const groups = await picker
    .locator("optgroup")
    .evaluateAll((all) => all.map((g) => (g as HTMLOptGroupElement).label));
  expect(groups[0]).toBe("Index fund");
  expect(groups.at(-1)).toBe("Classic (uncorrelated)");
  expect(groups.slice(1, -1)).toEqual([...groups.slice(1, -1)].sort());

  await page.getByLabel("Execution date").fill("2024-01-02");
  const symbols = ["AEGIDX", "CURELL", "EMBERA", "FLUXIA", "GRIDUM", "NOVARA"];
  for (const symbol of symbols) {
    await picker.selectOption(symbol);
    await page.getByLabel("Quantity", { exact: true }).fill("20");
    await page
      .getByRole("button", { name: "Simulate buy", exact: true })
      .click();
    await expect(
      page.getByRole("status").filter({ hasText: `Bought 20 ${symbol}` }),
    ).toBeVisible();
  }
  // A new date reloads quotes without losing the selected asset.
  await page.getByLabel("Execution date").fill("2024-01-03");
  await expect(picker).toHaveValue("NOVARA");

  const allocation = page.getByRole("list", {
    name: "Market-value allocation",
  });
  await expect(allocation.getByRole("listitem")).toHaveCount(7);
  const swatches = await allocation
    .locator("i")
    .evaluateAll((all) => all.map((i) => getComputedStyle(i).backgroundColor));
  expect(new Set(swatches).size).toBe(7);

  await page.getByRole("button", { name: "Risk Lab", exact: true }).click();
  await expect(page.getByTestId("risk-var99")).toHaveText(/^\$[\d,]+\.\d{2}$/);
  await expect(page.getByTestId("risk-var99")).not.toHaveText("$0.00");
  await page.screenshot({
    path: testInfo.outputPath("market-data.png"),
    fullPage: true,
  });
});
