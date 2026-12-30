import { defineConfig } from '@playwright/test'

/**
 * End-to-end tests: a real browser against a running TaskFlow.
 *
 * They create accounts, projects and tasks, so they need a system of their own that starts empty. There is no
 * default address on purpose; infrastructure/scripts/run-e2e.ps1 starts such a system and sets E2E_BASE_URL.
 */
if (!process.env.E2E_BASE_URL) {
  throw new Error('E2E_BASE_URL is not set. Run infrastructure/scripts/run-e2e.ps1, which starts a temporary system and these tests.')
}

export default defineConfig({
  testDir: './e2e',
  outputDir: './test-results',
  // One story, told in order: each test continues with what the previous ones created.
  workers: 1,
  retries: 0,
  forbidOnly: Boolean(process.env.CI),
  // Generous, because a laptop that is busy or on battery runs these many times slower. One step may take twice the 15 s that the
  // web app itself allows for a request (src/api/client.ts); with less, a slow computer looks like a fault.
  timeout: 300_000,
  expect: { timeout: 30_000 },
  reporter: 'list',
  use: {
    baseURL: process.env.E2E_BASE_URL,
    channel: 'chrome', // the installed Chrome; no separate browser download
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
})
