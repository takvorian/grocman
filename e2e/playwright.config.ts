import { defineConfig, devices } from '@playwright/test';
import { BASE_URL, BROWSER_LOCALE } from './support/stack';

const SECOND = 1000;
const MINUTE = 60 * SECOND;
const BROWSER = { ...devices['Desktop Chrome'], locale: BROWSER_LOCALE };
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
  // The CI step has 22 minutes (.github/workflows/ci.yml) and first starts the stack: what is left over is for that and
  // for the report of a hanging run. The whole suite takes 5 to 8 minutes. A test that imports may wait for others and
  // take about 20 minutes in all (`leaveTimeForImports`): a run in which one really does hangs, and ends here before.
  globalTimeout: IS_CI ? 18 * MINUTE : 0,
  retries: 0,
  workers: 4,
  timeout: 90 * SECOND,
  expect: { timeout: 20 * SECOND },
  reporter: [['list'], ['html', { open: 'never', outputFolder: './playwright-report' }]],
  use: {
    baseURL: BASE_URL,
    locale: BROWSER_LOCALE,
    // A test that imports has a long time limit, because it can have to wait for others: a control that never comes
    // must not keep them waiting until then, nor a page that never loads.
    actionTimeout: MINUTE,
    navigationTimeout: MINUTE,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure',
  },
  projects: [
    { name: 'administrator', testMatch: 'administrator.setup.ts', use: BROWSER },
    { name: 'barcodeServices', testMatch: 'barcodeServices.setup.ts', dependencies: ['administrator'], use: BROWSER },
    { name: 'notifications', testMatch: 'notifications.setup.ts', dependencies: ['administrator'], use: BROWSER },
    { name: 'chromium', dependencies: ['barcodeServices', 'notifications'], use: BROWSER },
  ],
});
