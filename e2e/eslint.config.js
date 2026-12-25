import js from '@eslint/js';
import playwright from 'eslint-plugin-playwright';
import tseslint from 'typescript-eslint';

const NO_TEXT = 'Q-QA-5: name the text by its key, t(\'web.…\'); a test contains no text of the application.';
const LETTERS = '/\\p{L}/u';
/** A string, template or regular expression with letters, written where a text of the page is expected. */
const written = (parent) => [
  `${parent} > Literal[value=${LETTERS}]`,
  `${parent} > Literal[regex.pattern=${LETTERS}]`,
  `${parent} > TemplateLiteral > TemplateElement[value.raw=${LETTERS}]`,
];
const TEXT_PLACES = [
  'CallExpression[callee.property.name=/^getBy(Text|Label|Title|Placeholder|AltText)$/]',
  'CallExpression[callee.property.name=/^to(HaveText|ContainText|HaveTitle|HaveAccessibleName|HaveAccessibleDescription)$/]',
  'CallExpression[callee.property.name=/^(getByRole|filter|selectOption)$/] > ObjectExpression > '
    + 'Property[key.name=/^(name|hasText|hasNotText|label)$/]',
];

export default tseslint.config(
  { ignores: ['node_modules/**', 'playwright-report/**', 'test-results/**', '.auth/**'] },
  js.configs.recommended,
  {
    files: ['**/*.ts'],
    extends: [tseslint.configs.strictTypeChecked, playwright.configs['flat/recommended']],
    languageOptions: { parserOptions: { projectService: true } },
    rules: {
      '@typescript-eslint/restrict-template-expressions': ['error', { allowNumber: true }],
      'no-restricted-syntax': ['error',
        ...TEXT_PLACES.flatMap(written).map((selector) => ({ selector, message: NO_TEXT }))],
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
  { files: ['scripts/**/*.mjs'], languageOptions: { globals: { console: 'readonly', process: 'readonly', URL: 'readonly' } } },
);
