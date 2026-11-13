import { defineConfig, devices } from "@playwright/test"

import { E2E_BASE_URL, E2E_PORT, e2eServerEnv } from "./tests/e2e/support/env"

// E2E smoke (TECH §9.3) protiv produkcionog servera (`next start`, SW radi samo u produkciji, D62)
// nad posebnom bazom `trening_e2e` (D63-m6). Pokretanje jednom komandom: `pnpm test:e2e`
// (priprema baze, build, testovi). Testovi dele seed nalog, pa idu redom (1 worker).
// Trace, video i automatski screenshotovi su isključeni: forme sadrže lokalne test kredencijale.

export default defineConfig({
  testDir: "./tests/e2e",
  testMatch: "**/*.spec.ts",
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: 0,
  reporter: "list",
  timeout: 180_000,
  expect: { timeout: 15_000 },
  outputDir: "test-results/artifacts",
  globalTeardown: "./tests/e2e/global-teardown.ts",
  use: {
    baseURL: E2E_BASE_URL,
    trace: "off",
    video: "off",
    screenshot: "off",
    locale: "sr-Latn-RS",
    timezoneId: "Europe/Belgrade",
    serviceWorkers: "allow",
  },
  projects: [
    {
      name: "mobile-chrome",
      // Pixel 7 (Chromium, touch, mobilni UA), sužen na 375px (najuži ciljani telefon).
      use: { ...devices["Pixel 7"], viewport: { width: 375, height: 812 } },
    },
  ],
  webServer: {
    command: `pnpm exec next start -p ${E2E_PORT}`,
    url: `${E2E_BASE_URL}/login`,
    reuseExistingServer: false,
    timeout: 120_000,
    env: e2eServerEnv(),
    stdout: "ignore",
    stderr: "pipe",
  },
})
