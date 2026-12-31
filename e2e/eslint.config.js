import js from '@eslint/js';
import playwright from 'eslint-plugin-playwright';
import tseslint from 'typescript-eslint';
import noWrittenText from './eslint/no-written-text.js';

const NO_TIMER = 'Q-QA-5: never wait for a time; wait for what the user sees.';
const TIMERS = ['setTimeout', 'setInterval'];
const LONGEST_LINE = 120;

export default tseslint.config(
  { ignores: ['node_modules/**', 'playwright-report/**', 'test-results/**', '.auth/**'] },
  js.configs.recommended,
  { rules: { 'max-len': ['error', { code: LONGEST_LINE }] } },
  {
    files: ['**/*.ts'],
    extends: [tseslint.configs.strictTypeChecked, playwright.configs['flat/recommended']],
    languageOptions: { parserOptions: { projectService: true } },
    plugins: { grocman: { rules: { 'no-written-text': noWrittenText } } },
    rules: {
      '@typescript-eslint/restrict-template-expressions': ['error', { allowNumber: true }],
      'grocman/no-written-text': 'error',
      'no-restricted-globals': ['error', ...TIMERS.map((name) => ({ name, message: NO_TIMER }))],
      // `test.setTimeout` is no timer: it limits how long the test may take.
      'no-restricted-properties': ['error',
        { property: 'setTimeout', allowObjects: ['test'], message: NO_TIMER },
        { property: 'setInterval', message: NO_TIMER }],
      'no-restricted-imports': ['error', ...['node:timers', 'node:timers/promises', 'timers', 'timers/promises']
        .map((name) => ({ name, message: NO_TIMER }))],
      'playwright/no-wait-for-timeout': 'error',
      'playwright/no-networkidle': 'error',
      'playwright/no-skipped-test': 'error',
      'playwright/no-force-option': 'error',
      'playwright/no-raw-locators': ['error', { allowed: ['html'] }],
      // Actions shared by tests assert what they wait for.
      'playwright/no-standalone-expect': 'off',
      'playwright/expect-expect': ['error', { assertFunctionPatterns: ['^expect'] }],
    },
  },
  {
    // The set-up also runs against a kept stack, whose administrator has changed the password already.
    files: ['tests/*.setup.ts'],
    rules: { 'playwright/no-conditional-in-test': 'off', 'playwright/no-conditional-expect': 'off' },
  },
  {
    // Tests of `node:test`, not of Playwright: no page, no browser.
    files: ['grocy/*.test.ts'],
    rules: {
      ...Object.fromEntries(Object.keys(playwright.configs['flat/recommended'].rules)
        .filter((name) => name.startsWith('playwright/')).map((name) => [name, 'off'])),
      '@typescript-eslint/no-floating-promises': ['error',
        { allowForKnownSafeCalls: [{ from: 'package', name: 'test', package: 'node:test' }] }],
    },
  },
  {
    files: ['scripts/**/*.mjs', 'eslint/**/*.js'],
    languageOptions: { globals: { console: 'readonly', process: 'readonly', URL: 'readonly' } },
  },
);
