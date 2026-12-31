import { readFile } from 'node:fs/promises';
import type { Locator, Page } from '@playwright/test';
import { Api } from '../support/api';
import type { App } from '../support/app';
import { EditableTable } from '../support/editableTable';
import { PRODUCT_GROUPS_WAIT_MILLISECONDS } from '../support/exclusive';
import { numberIn } from '../support/formats';
import type { MasterData, NamedRecord } from '../support/masterData';
import { expect, test } from '../support/test';
import { uniqueMark, uniqueName } from '../support/unique';

const WRITER = { permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'] } as const;

interface Product extends NamedRecord {
  version: number;
}

type ThreeProducts = [NamedRecord, NamedRecord, NamedRecord];

/** Three products that one search finds, in the order of their names. */
async function threeProducts(masterData: MasterData, mark: string): Promise<ThreeProducts> {
  const unit = await masterData.unit('Pack', 'PACKAGE');
  return await Promise.all(['A flour', 'B sugar', 'C yeast']
    .map((name) => masterData.product(`${name} ${mark}`, unit))) as ThreeProducts;
}

/** W06.1: the table with the products of this test alone. */
async function openTable(page: Page, app: App, mark: string): Promise<EditableTable> {
  await page.goto('/products/bulk');
  await app.field('web.products.search').fill(mark);
  const table = new EditableTable(app, 'web.products.bulk.title');
  // The head and the three products that were searched for.
  await expect(table.grid.getByRole('row')).toHaveCount(4);
  return table;
}

/** Between two keys of a person, Enter included: with 50 ms or less they are those of a hand scanner (W04.4, W06.3). */
const KEY_PAUSE_MILLISECONDS = 120;

/** W06.2: types into a cell like a person and goes on with Enter. */
async function type(page: Page, cell: Locator, text: string): Promise<void> {
  await cell.click();
  await page.keyboard.type(text, { delay: KEY_PAUSE_MILLISECONDS });
  await page.keyboard.press('Enter');
  await expect(cell).toHaveText(text);
}

/** Of each test itself, as every test has it; waiting for the product groups comes on top. */
const OWN_TIME_MILLISECONDS = 90_000;
test.describe.configure({ timeout: OWN_TIME_MILLISECONDS + PRODUCT_GROUPS_WAIT_MILLISECONDS });

test('Q-QA-5 W06.2 W06.3 W06.4 FM-P-7: products are changed by typing, pasting and for a selection, and saved together',
  async ({ app, context, masterData, page, users }) => {
  await users.signedIn({ ...WRITER, language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const mark = uniqueMark();
  const group = await masterData.productGroup('Baking');
  const products = await threeProducts(masterData, mark);
  const [flour, sugar, yeast] = products;
  const table = await openTable(page, german, mark);
  const pasted = [[`Fine ${mark}`, `F${mark}`], [`Brown ${mark}`, `B${mark}`]] as const;
  const [minStock, tare] = [2.5, 14];

  const showColumns = (set: string) => german.field('web.grid.sets.label').selectOption({ label: t(set) });

  await test.step('type into cells of the amounts (W06.1, W06.2)', async () => {
    await showColumns('web.products.amounts.title');
    await type(page, await table.cell(flour.name, 'web.products.minStock'), numberIn('de', minStock));
    await type(page, await table.cell(yeast.name, 'web.products.amounts.tareWeight'), numberIn('de', tare));
    await expect(page.getByText(t('web.products.bulk.count', [2, 2]), { exact: true })).toBeVisible();
    await showColumns('web.products.general.title');
  });

  await test.step('paste a block of two rows and two columns (W06.2)', async () => {
    await context.grantPermissions(['clipboard-read', 'clipboard-write']);
    await page.evaluate((text) => navigator.clipboard.writeText(text), pasted.map((row) => row.join('\t')).join('\n'));
    await (await table.cell(flour.name, 'web.products.description')).click();
    await page.keyboard.press('Control+V');
    for (const [index, product] of [flour, sugar].entries()) {
      await expect(await table.cell(product.name, 'web.products.description'))
        .toHaveText(pasted[index]?.[0] ?? '');
      await expect(await table.cell(product.name, 'web.products.labelText')).toHaveText(pasted[index]?.[1] ?? '');
    }
  });

  await test.step('set the product group of a selection (W06.3)', async () => {
    for (const product of [sugar, yeast]) {
      await german.field('web.grid.selectRow', table.grid, [product.name]).check();
    }
    const form = page.getByRole('form', { name: t('web.grid.set.title'), exact: true });
    await german.field('web.grid.set.field', form).selectOption({ label: t('web.products.group') });
    await german.field('web.grid.set.value', form).selectOption({ label: group.name });
    await german.button('web.grid.set.apply', form).click();
    await expect(await table.cell(sugar.name, 'web.products.group')).toHaveText(group.name);
    await expect(await table.cell(yeast.name, 'web.products.group')).toHaveText(group.name);
    await expect(page.getByText(t('web.products.bulk.count', [8, 3]), { exact: true })).toBeVisible();
  });

  const api = new Api(page.request);
  const read = () => Promise.all(products.map(({ id }) => api.get<Product>(`/products/${id}`)));

  await test.step('nothing is stored before saving, everything afterwards (W06.4)', async () => {
    expect((await read()).map(({ version }) => version)).toEqual([0, 0, 0]);
    await german.button('web.form.save').click();
    await expect(page.getByText(t('web.products.bulk.saved', [3]), { exact: true })).toBeVisible();
    await expect(page.getByText(t('web.products.bulk.count', [0, 0]), { exact: true })).toBeVisible();
  });

  const [savedFlour, savedSugar, savedYeast] = await read();
  expect(savedFlour).toMatchObject({ minStockAmount: minStock, description: pasted[0][0], labelText: pasted[0][1] });
  expect(savedFlour).not.toHaveProperty('productGroup');
  expect(savedSugar)
    .toMatchObject({ description: pasted[1][0], labelText: pasted[1][1], productGroup: { id: group.id } });
  expect(savedYeast).toMatchObject({ tareWeight: tare, productGroup: { id: group.id } });
});

test('Q-QA-5 W06.4 FM-P-7: a value another user has saved meanwhile is not overwritten without a question', async ({
  app, administrator, masterData, page, t, users,
}) => {
  await users.signedIn(WRITER);
  const mark = uniqueMark();
  const [flour, sugar] = await threeProducts(masterData, mark);
  const table = await openTable(page, app, mark);
  const labelText = 'web.products.labelText';
  const [mine, theirs, ofSugar] = [uniqueName('Mine'), uniqueName('Theirs'), uniqueName('Sugar')];
  const cell = await table.cell(flour.name, labelText);

  await test.step('two users change the same field', async () => {
    await type(page, cell, mine);
    await type(page, await table.cell(sugar.name, labelText), ofSugar);
    const { version } = await administrator.get<Product>(`/products/${flour.id}`);
    await administrator.patch('/products', { products: [{ id: flour.id, version, labelText: theirs }] });
  });

  await test.step('saving is refused as a whole and says why', async () => {
    await app.button('web.form.save').click();
    await expect(page.getByText(t('web.products.bulk.conflict', [1]), { exact: true })).toBeVisible();
    await expect(page.getByRole('button', { exact: true,
      name: t('web.grid.problem.cell', [flour.name, t(labelText), t('web.grid.conflict', [theirs])]) })).toBeVisible();
    expect(await administrator.get(`/products/${sugar.id}`)).not.toHaveProperty('labelText');
  });

  await test.step('saving again asks; "keep editing" saves nothing', async () => {
    await app.button('web.form.save').click();
    const question = page.getByRole('alertdialog', { name: t('web.products.bulk.overwrite.title'), exact: true });
    await expect(question.getByText(t('web.products.bulk.overwrite.message', [1]), { exact: true })).toBeVisible();
    await app.button('web.form.keepEditing', question).click();
    await expect(question).toBeHidden();
    await expect(cell).toHaveText(mine);
    expect(await administrator.get(`/products/${flour.id}`)).toMatchObject({ labelText: theirs });
  });

  await test.step('with the other value taken, the rest is saved', async () => {
    await app.button('web.grid.problem.takeAt', page, [flour.name, t(labelText)]).click();
    await expect(cell).toHaveText(theirs);
    await app.button('web.form.save').click();
    await expect(page.getByText(t('web.products.bulk.saved', [1]), { exact: true })).toBeVisible();
    expect(await administrator.get(`/products/${flour.id}`)).toMatchObject({ labelText: theirs });
    expect(await administrator.get(`/products/${sugar.id}`)).toMatchObject({ labelText: ofSugar });
  });
});

test('Q-QA-5 W06.5 FM-P-7: the table is exported, changed as a file and imported again', async ({
  app, masterData, page, t, users,
}) => {
  await users.signedIn(WRITER);
  const mark = uniqueMark();
  const pack = await masterData.unit('Pack', 'PACKAGE');
  const [before, after, ofSugar] = [uniqueName('Before'), uniqueName('After'), uniqueName('Sugar')];
  const flour = await masterData.product(`A flour ${mark}`, pack, { labelText: before });
  const sugar = await masterData.product(`B sugar ${mark}`, pack, { labelText: ofSugar });
  const yeast = await masterData.product(`C yeast ${mark}`, pack);
  const table = await openTable(page, app, mark);

  const exported = await test.step('export the three products', async () => {
    await app.button('web.products.bulk.export.open').click();
    const dialog = app.dialog('web.products.bulk.export.title');
    await expect(dialog.getByText(t('web.products.bulk.export.found', [3]), { exact: true })).toBeVisible();
    const download = page.waitForEvent('download');
    await app.button('web.products.bulk.export.download', dialog).click();
    const text = await readFile(await (await download).path(), 'utf-8');
    for (const { name } of [flour, sugar, yeast]) {
      expect(text).toContain(name);
    }
    return text;
  });

  await test.step('the preview says what the changed file would do, and nothing is stored yet', async () => {
    await app.button('web.products.bulk.import.open').click();
    const dialog = app.dialog('web.products.bulk.import.title');
    await dialog.getByLabel(t('web.products.bulk.import.file'), { exact: true }).setInputFiles({ name: `${mark}.csv`,
      mimeType: 'text/csv', buffer: Buffer.from(exported.replace(before, after)) });
    await app.button('web.products.bulk.import.check', dialog).click();
    await expect(dialog.getByText(t('web.products.bulk.import.counts', [0, 1, 2, 0]), { exact: true })).toBeVisible();
    await expect(dialog.getByText(
      t('web.products.bulk.import.changedValue', [t('web.products.labelText'), before, after]), { exact: true }))
      .toBeVisible();
    expect(await new Api(page.request).get(`/products/${flour.id}`)).toMatchObject({ labelText: before });
  });

  await test.step('the import stores the change, and the table shows it', async () => {
    const dialog = app.dialog('web.products.bulk.import.title');
    await app.button('web.products.bulk.import.start', dialog).click();
    await expect(dialog.getByText(t('web.products.bulk.import.done'), { exact: true })).toBeVisible();
    await dialog.getByRole('button', { name: t('web.dialog.close'), exact: true }).last().click();
    await expect(dialog).toBeHidden();
    await expect(await table.cell(flour.name, 'web.products.labelText')).toHaveText(after);
    await expect(await table.cell(sugar.name, 'web.products.labelText')).toHaveText(ofSugar);
    expect(await new Api(page.request).get(`/products/${flour.id}`)).toMatchObject({ labelText: after });
  });
});
