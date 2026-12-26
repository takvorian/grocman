/** The rules of eslint.config.js that keep texts and sleeping out of the tests, tried with snippets (`npm run check`). */
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { ESLint } from 'eslint';
import tseslint from 'typescript-eslint';

const TEXT = 'grocman/no-written-text';
const RAW_LOCATOR = 'playwright/no-raw-locators';
const TIMERS = ['no-restricted-globals', 'no-restricted-properties', 'no-restricted-imports'];
const RULES = [TEXT, RAW_LOCATOR, 'playwright/no-wait-for-timeout', ...TIMERS];

// The configuration as it is, without the rules that need the types of a file in the project.
const eslint = new ESLint({
  cwd: fileURLToPath(new URL('..', import.meta.url)),
  overrideConfig: [{ ...tseslint.configs.disableTypeChecked, files: ['**/*.ts'] }],
});

async function refusedBy(code, filePath) {
  const [{ messages }] = await eslint.lintText(code, { filePath });
  const broken = messages.find(({ fatal }) => fatal);
  assert.equal(broken, undefined, broken?.message);
  return messages.map(({ ruleId }) => ruleId).filter((rule) => RULES.includes(rule));
}

const PLACES = ['tests/snippet.spec.ts', 'support/snippet.ts'];

const REFUSED = {
  'a string': [TEXT, `page.getByText('Save');`],
  'a regular expression': [TEXT, `page.getByLabel(/save/i);`],
  'a template': [TEXT, 'page.getByTitle(`Save ${n}`);'],
  'the name of a role': [TEXT, `page.getByRole('button', { name: 'Save', exact: true });`],
  'the name with a type assertion': [TEXT, `page.getByRole('button', { name: 'Save' as string });`],
  'a filter': [TEXT, `rows.filter({ hasText: 'Save' });`],
  'an array': [TEXT, `expect(rows).toHaveText(['Save', 'Cancel']);`],
  'a concatenation': [TEXT, `page.getByRole('button', { name: 'Save' + ' x' });`],
  'a concatenation with a value': [TEXT, `page.getByRole('button', { name: 'Save ' + n });`],
  'a condition': [TEXT, `page.getByText(x ? 'Save' : 'x');`],
  'a fallback': [TEXT, `page.getByText(x ?? 'Save');`],
  'new RegExp': [TEXT, `expect(row).toHaveText(new RegExp('Save'));`],
  'RegExp without new': [TEXT, `expect(row).toHaveText(RegExp('Save'));`],
  'a joined array': [TEXT, `expect(row).toHaveText(['Save', 'x'].join(' '));`],
  'a constant': [TEXT, `const label = 'Save'; page.getByRole('button', { name: label });`],
  'a constant in shorthand': [TEXT, `const name = 'Save'; page.getByRole('button', { name });`],
  'a constant list': [TEXT, `const labels = ['Save', 'Cancel'] as const; expect(rows).toHaveText(labels);`],
  'the attribute aria-label': [TEXT, `expect(x).toHaveAttribute('aria-label', 'Save');`],
  'the attribute title': [TEXT, `expect(x).toHaveAttribute('title', /Save/);`],
  'the attribute placeholder': [TEXT, `expect(x).toHaveAttribute('placeholder', 'Search');`],
  'the title of the document': [TEXT, `expect(page).toHaveTitle('Products');`],
  'the accessible name': [TEXT, `expect(x).toHaveAccessibleName('Save');`],
  'the accessible description': [TEXT, `expect(x).toHaveAccessibleDescription('Save');`],
  'the accessible error message': [TEXT, `expect(x).not.toHaveAccessibleErrorMessage('Save');`],
  'an aria snapshot': [TEXT, 'expect(x).toMatchAriaSnapshot(`- button "Save"`);'],
  'an option by its text': [TEXT, `list.selectOption('Save');`],
  'an option by its label': [TEXT, `list.selectOption([{ label: 'Save' }]);`],
  'a heading of the frame': [TEXT, `app.heading('Products');`],
  'a picture of the frame': [TEXT, `await app.expectPicture('Red lentils');`],
  'a row of the frame': [TEXT, `app.row('Kilogram');`],
  'the menu of a row of the frame': [TEXT, `await app.chooseRowAction('Kilogram', 'web.list.delete');`],
  'a CSS class': [RAW_LOCATOR, `page.locator('.p-button');`],
  'waitForTimeout': ['playwright/no-wait-for-timeout', `test('x', async ({ page }) => { await page.waitForTimeout(5); });`],
  'setTimeout': [TIMERS[0], `await new Promise((r) => setTimeout(r, 100));`],
  'setInterval': [TIMERS[0], `setInterval(() => undefined, 100);`],
  'globalThis.setTimeout': [TIMERS[1], `globalThis.setTimeout(() => undefined, 100);`],
  'timers of Node': [TIMERS[2], `import { setTimeout as sleep } from 'node:timers/promises'; await sleep(5);`],
};

const ACCEPTED = {
  'texts by key': `page.getByRole('button', { name: t('web.form.save'), exact: true });`,
  'a text by key with a mark around it': 'expect(tab).toHaveText(`${t(\'web.products.tab.barcodes\')} (1)`);',
  'a choice between keys': `page.getByText(x ? t('web.list.yes') : t('web.list.no'));`,
  'a list of texts by key': `expect(rows).toHaveText([t('web.list.yes'), name]);`,
  'a constant from a key': `const label = t('web.form.save'); page.getByRole('button', { name: label });`,
  'unique data of its own': 'const name = `Lentils ${mark}`; page.getByRole(\'link\', { name, exact: true }); app.heading(name); app.row(name);',
  'a picture by its key': `await app.expectPicture(t('web.products.picture.alt', [name]));`,
  'data from a fixture': `field('web.products.group').selectOption({ label: group.name });`,
  'an option by its value': `list.selectOption({ value: 'BEST_BEFORE' });`,
  'its own input': `const name = 'Lentils'; field('web.products.name').fill(name); expect(input).toHaveValue('Lentils');`,
  'numbers': 'expect(cell).toHaveText(`500 ${gram.abbreviation}`); expect(cell).toHaveText(\'1.234,5\');',
  'addresses': `page.goto('/products/new'); expect(page).toHaveURL(/products/);`,
  'states': `expect(input).toHaveAttribute('aria-invalid', 'true'); expect(page.locator('html')).toHaveAttribute('lang', 'en');`,
};

for (const place of PLACES) {
  for (const [form, [rule, code]] of Object.entries(REFUSED)) {
    test(`refused in ${place}: ${form}`, async () => {
      assert.ok((await refusedBy(code, place)).includes(rule), `accepted: ${code}`);
    });
  }
  for (const [form, code] of Object.entries(ACCEPTED)) {
    test(`accepted in ${place}: ${form}`, async () => {
      assert.deepEqual(await refusedBy(code, place), []);
    });
  }
}
