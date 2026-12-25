import type { Locator, Page } from "@playwright/test";

// Presentation helpers for the recorded demo. They only draw on top of the page and never
// change application state. Styles are set through the DOM, not style attributes, because
// the app's Content-Security-Policy may block inline styles.

const OVERLAY_ID = "aegis-demo-overlay";
const TOTAL_STEPS = 5;

type Line = { text: string; css: string };

async function draw(page: Page, box: string, lines: Line[]) {
  await page.evaluate(
    ({ id, box, lines }) => {
      document.getElementById(id)?.remove();
      const overlay = document.createElement("div");
      overlay.id = id;
      overlay.setAttribute("aria-hidden", "true");
      overlay.style.cssText = `${box};position:fixed;z-index:2147483647;pointer-events:none;box-sizing:border-box;font-family:Inter,system-ui,sans-serif;color:#f4f1ea`;
      for (const line of lines) {
        const row = document.createElement("div");
        row.textContent = line.text;
        row.style.cssText = line.css;
        overlay.appendChild(row);
      }
      document.body.appendChild(overlay);
    },
    { id: OVERLAY_ID, box, lines },
  );
}

/** Full-screen card for the opening and closing. */
export const title = (page: Page, heading: string, detail: string) =>
  draw(
    page,
    "inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:20px;padding:48px;text-align:center;background:#0b1019",
    [
      {
        text: "Λ AEGIS",
        css: "font-size:20px;letter-spacing:.3em;color:#d7b880",
      },
      {
        text: heading,
        css: "font-size:46px;font-weight:600;line-height:1.2;max-width:980px;text-wrap:balance",
      },
      {
        text: detail,
        css: "font-size:22px;line-height:1.5;max-width:980px;text-wrap:balance;white-space:pre-line;color:#a3afc2",
      },
    ],
  );

/** Caption along the bottom of the screen. */
export const caption = (
  page: Page,
  step: number,
  heading: string,
  detail: string,
) =>
  draw(
    page,
    "left:0;right:0;bottom:0;padding:18px 48px 22px;background:#0b1019;border-top:2px solid #d7b880",
    [
      {
        text: `STEP ${step} OF ${TOTAL_STEPS}`,
        css: "font-size:14px;letter-spacing:.2em;color:#d7b880;margin-bottom:4px",
      },
      { text: heading, css: "font-size:28px;font-weight:600;line-height:1.3" },
      {
        text: detail,
        css: "font-size:19px;line-height:1.45;margin-top:4px;color:#c3ccda",
      },
    ],
  );

export const clearOverlay = (page: Page) =>
  page.evaluate((id) => document.getElementById(id)?.remove(), OVERLAY_ID);

/** Centre an element above the caption and outline it. */
export const spotlight = (locator: Locator) =>
  locator.evaluate((el) => {
    const node = el as HTMLElement;
    const free = window.innerHeight - 150;
    const { top, height } = node.getBoundingClientRect();
    window.scrollBy({ top: top - Math.max(24, (free - height) / 2) });
    node.style.outline = "3px solid #d7b880";
    node.style.outlineOffset = "4px";
  });

export const unspotlight = (locator: Locator) =>
  locator.evaluate((el) => {
    (el as HTMLElement).style.outline = "";
  });

/** Give viewers time to read what is on screen. */
export const hold = (page: Page, ms: number) => page.waitForTimeout(ms);
