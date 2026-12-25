import { defineConfig, devices } from "@playwright/test";

// Optional presentation recording, used only by `npm run demo:record`. The default config
// discovers ./e2e, so normal test runs and CI never pick this up.
export default defineConfig({
  testDir: "./e2e-demo",
  outputDir: "./demo-output",
  workers: 1,
  retries: 0,
  timeout: 4 * 60_000,
  reporter: "list",
  use: {
    ...devices["Desktop Chrome"],
    baseURL: process.env.E2E_BASE_URL || "http://localhost:5173",
    viewport: { width: 1280, height: 720 },
    video: { mode: "on", size: { width: 1280, height: 720 } },
    // A trace would contain the throwaway account's session cookies.
    trace: "off",
    launchOptions: {
      slowMo: 150,
      ...(process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH && {
        executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH,
      }),
    },
  },
});
