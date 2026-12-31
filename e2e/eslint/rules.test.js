/** The rules of eslint.config.js for texts, sleeping and long lines, tried with snippets (`npm run check`). */
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { ESLint } from 'eslint';
import tseslint from 'typescript-eslint';

const TEXT = 'grocman/no-written-text';
const RAW_LOCATOR = 'playwright/no-raw-locators';
const TIMERS = ['no-restricted-globals', 'no-restricted-properties', 'no-restricted-imports'];
const LONG_LINE = 'max-len';
const RULES = [TEXT, RAW_LOCATOR, 'playwright/no-wait-for-timeout', ...TIMERS, LONG_LINE];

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
  'the choices of a booking': [TEXT, `await dialog.expectChoices(['Use first', name]);`],
  'the confirmation of a booking': [TEXT, `await dialog.book('2 packs of butter');`],
  'the name of a new product': [TEXT, `await creation.create('Honey');`],
  'the confirmation of a first stock': [TEXT, `await creation.createWithStock(name, '2 jars of honey');`],
  'the sums of the journal': [TEXT, `await journal.expectSums([...sumOf(4), 'none']);`],
  'a cell of an editable table': [TEXT, `await table.cell('Lentils', 'web.products.labelText');`],
  'the record of a question of the import': [TEXT, `importPage.question('Gramm', 'UNIT_KIND');`],
  'a fact about a record': [TEXT, `await app.expectFact('web.products.group', 'Spices');`],
  'an input in an editable table': [TEXT, `await table.edit('Lentils', 'web.products.labelText', 'Red');`],
  'what is said of an entry before it is saved': [TEXT, `await view.expectPlanned(entry, 'transfer', ['Moved']);`],
  'the same behind a constant': [TEXT, `const said = ['Moved']; await view.expectPlanned(entry, 'transfer', said);`],
  'the key of a booking in the journal': [TEXT, `await journal.expectRow('SPOIL', product, { key: 'Mould' });`],
  'the states of a booking in the journal': [TEXT, `journal.expectRow('MERGE', product, { states: ['Cooked'] });`],
  'the states of one of several bookings': [TEXT, `journal.expectRows('MERGE', product, [{ states: ['Cooked'] }]);`],
  'the menu of a row that stays open': [TEXT, `await app.openRowMenu('Kilogram');`],
  'the key of one of several bookings': [TEXT, `await journal.expectRows('SPOIL', product, [{ key: 'Mould' }]);`],
  'an argument of an input of a booking by key': [TEXT, `dialog.input('web.bookings.purchase.price', ['EUR']);`],
  'an argument of the effects of a booking by key': [TEXT, `dialog.effects('web.bookings.split.effect', ['one']);`],
  'a CSS class': [RAW_LOCATOR, `page.locator('.p-button');`],
  'waitForTimeout': ['playwright/no-wait-for-timeout',
    `test('x', async ({ page }) => { await page.waitForTimeout(5); });`],
  'an argument of a region by key': [TEXT, `app.region('web.units.unit.heading', ['Kilogram']);`],
  'an argument of a dialog by key': [TEXT, `german.dialog('web.products.prices.newTitle', ['Lentils']);`],
  'an argument of a button by key': [TEXT, `app.button('web.grid.problem.takeAt', page, [name, 'Short text']);`],
  'an argument of a field by key': [TEXT, `app.field('web.labels.list.copiesOf', page, [x ? 'Rice' : 'Lentils']);`],
  'an argument with a type assertion': [TEXT, `app.region('web.units.unit.heading', ['Kilogram'] as const);`],
  'a composed argument without a value': [TEXT, `app.region('web.units.unit.heading', ['Kilo' + 'gram']);`],
  'arguments behind a constant': [TEXT, `const a = ['Kilogram']; app.region('web.units.unit.heading', a);`],
  'arguments in a condition': [TEXT, `app.region('web.units.unit.heading', x ? ['Kilogram'] : []);`],
  'arguments in a fallback': [TEXT, `app.region('web.units.unit.heading', x ?? ['Kilogram']);`],
  'a condition behind a constant': [TEXT, `const a = x ? [] : ['Kilogram']; app.dialog('web.units.unit.heading', a);`],
  'an argument concatenated from literals': [TEXT, `app.region('web.units.unit.heading', ['Kilo'.concat('gram')]);`],
  'a line of more than 120 characters': [LONG_LINE, `test('${'x'.repeat(120)}', () => undefined);`],
  'setTimeout': [TIMERS[0], `await new Promise((r) => setTimeout(r, 100));`],
  'setInterval': [TIMERS[0], `setInterval(() => undefined, 100);`],
  'globalThis.setTimeout': [TIMERS[1], `globalThis.setTimeout(() => undefined, 100);`],
  'globalThis.setInterval': [TIMERS[1], `globalThis.setInterval(() => undefined, 100);`],
  'an interval of a test': [TIMERS[1], `test.setInterval(() => undefined, 100);`],
  'timers of Node': [TIMERS[2], `import { setTimeout as sleep } from 'node:timers/promises'; await sleep(5);`],
};

const ACCEPTED = {
  'the time limit of a test': `test.setTimeout(100);`,
  'texts by key': `page.getByRole('button', { name: t('web.form.save'), exact: true });`,
  'a text by key with a mark around it': 'expect(tab).toHaveText(`${t(\'web.products.tab.barcodes\')} (1)`);',
  'a choice between keys': `page.getByText(x ? t('web.list.yes') : t('web.list.no'));`,
  'a list of texts by key': `expect(rows).toHaveText([t('web.list.yes'), name]);`,
  'a constant from a key': `const label = t('web.form.save'); page.getByRole('button', { name: label });`,
  'unique data of its own': 'const name = `Lentils ${mark}`; page.getByRole(\'link\', { name, exact: true }); '
    + 'app.heading(name); app.row(name);',
  'an argument from the data of the test': `app.region('web.units.unit.heading', [crate.name, days, t(labelText)]);`,
  'an argument composed with a value': 'app.region(\'web.units.unit.heading\', [`Crate ${mark}`, `1 ${pack.name}`]);',
  'an argument the test has typed': `const name = 'Rice'; input.fill(name); app.field('web.labels.of', page, [name]);`,
  'arguments of the test behind a constant': `const a = [crate.name, 2]; app.region('web.units.unit.heading', a);`,
  'arguments of the test in a condition': `app.region('web.units.unit.heading', x ? [crate.name] : undefined);`,
  'an argument concatenated with a value': `app.region('web.units.unit.heading', ['Rice '.concat(mark)]);`,
  'numbers and signs as arguments': `app.region('web.labels.sheet', [1, '2,5', '%']);`,
  'the arguments of a text': `const label = t('web.lookup.attempt', [service, 'NOT_FOUND']); input.fill(label);`,
  'other arrays of the same methods': `page.region(['Kilogram']); app.dialog('web.x', dialogOf(['Kilogram']));`,
  'a booking of the test': `await dialog.input('web.bookings.purchase.price', [currency]).fill('6.9');
    await dialog.expectChoices([t('web.bookings.consumption.useFirst'), stockPage.choiceOf(entry)]);
    dialog.effects('web.bookings.split.effect', ['1']); await dialog.book(stockPage.subject(3));
    await journal.expectSums([...sumOf(4), t('web.journal.totals.none')]);`,
  'a question about a record of the test': `importPage.question(unit.name, 'UNIT_KIND');`,
  'a fact about a record of the test': `await app.expectFact('web.products.group', product.productGroup);`,
  'a cell of a record of the test': `await table.edit(product.name, 'web.products.labelText', 'Red');`,
  'what is said of an entry by key': `const said = [t('web.booking.change.freezing')];
    await view.expectPlanned(entry, 'transfer', [t('web.booking.change.move', [pantry.name, cellar.name])]);
    await view.expectPlanned(entry, 'none', said);`,
  'the key of a booking by its key': `await journal.expectRow('SPOIL', product, { amount: 1, key: reason });
    await journal.expectRows('SPOIL', product, [{ key: t('common.key.SPOILAGE_REASON_MOULD') }]);`,
  'a new product with its first stock': `await creation.create(name);
    await creation.createWithStock(name, t('web.booking.done.row', [amount, name]));`,
  'the menu of a record that stays open': `await app.openRowMenu(product.name);`,
  'the states of several bookings by record': `await journal.expectRows('STATE_CHANGE', product,
    [{ amount: 1, states: [] }, { amount: 2, states: [cooked.name] }]);`,
  'the states of a booking by key and record': `await journal.expectRow('STATE_CHANGE', product,
    { amount: 1, states: [t('web.journal.withoutState'), cooked.name] });`,
  'a picture by its key': `await app.expectPicture(t('web.products.picture.alt', [name]));`,
  'data from a fixture': `field('web.products.group').selectOption({ label: group.name });`,
  'an option by its value': `list.selectOption({ value: 'BEST_BEFORE' });`,
  'its own input': `const name = 'Lentils';
    field('web.products.name').fill(name); expect(input).toHaveValue('Lentils');`,
  'numbers': 'expect(cell).toHaveText(`500 ${gram.abbreviation}`); expect(cell).toHaveText(\'1.234,5\');',
  'addresses': `page.goto('/products/new'); expect(page).toHaveURL(/products/);`,
  'states': `expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(page.locator('html')).toHaveAttribute('lang', 'en');`,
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
