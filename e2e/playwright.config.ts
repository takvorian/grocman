import { defineConfig, devices } from '@playwright/test';
import { BASE_URL, BROWSER_LOCALE } from './support/stack';

const SECOND = 1000;
const MINUTE = 60 * SECOND;
const IS_CI = process.env.CI !== undefined;

/**
 * Q-QA-5: the end-to-end tests against the stack of deploy/docker-compose.e2e.yml (scripts/e2e.sh). The time limits are
 * generous, because the stack may share its machine with other work. There are no retries: a test that passes only
 * sometimes is defective.
 */
export default defineConfig({
  testDir: './tests',
  outputDir: './test-results',
  fullyParallel: true,
  forbidOnly: IS_CI,
  // Ends a hanging run while the CI job still has the time to keep its report.
  globalTimeout: IS_CI ? 10 * MINUTE : 0,
  retries: 0,
  workers: 4,
  timeout: 90 * SECOND,
  expect: { timeout: 20 * SECOND },
  reporter: [['list'], ['html', { open: 'never', outputFolder: './playwright-report' }]],
  use: {
    baseURL: BASE_URL,
    locale: BROWSER_LOCALE,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure',
  },
  projects: [
    { name: 'setup', testMatch: '**/*.setup.ts', use: { ...devices['Desktop Chrome'], locale: BROWSER_LOCALE } },
    { name: 'chromium', dependencies: ['setup'], use: { ...devices['Desktop Chrome'], locale: BROWSER_LOCALE } },
  ],
});
