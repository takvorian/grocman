import { readFile } from 'node:fs/promises';
import type { Locator, Page } from '@playwright/test';
import { Api } from '../support/api';
import type { App } from '../support/app';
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
async function openTable(page: Page, app: App, mark: string): Promise<Locator> {
  await page.goto('/products/bulk');
  await app.field('web.products.search').fill(mark);
  const grid = page.getByRole('grid', { name: app.t('web.products.bulk.title'), exact: true });
  // The head and the three products that were searched for.
  await expect(grid.getByRole('row')).toHaveCount(4);
  return grid;
}

/** The cell of a product under the head of a column; a cell carries no name of its own. */
async function cellOf(app: App, grid: Locator, product: NamedRecord, column: string): Promise<Locator> {
  const heads = (await grid.getByRole('columnheader').allTextContents()).map((head) => head.trim());
  const index = heads.indexOf(app.t(column));
  expect(index, `column "${app.t(column)}" of ${heads.join(', ')}`).toBeGreaterThan(-1);
  return app.row(product.name, grid).getByRole('gridcell')
    .or(grid.getByRole('rowheader', { name: product.name, exact: true })).nth(index);
}

/** W06.2: types into a cell and goes on with Enter. */
async function type(page: Page, cell: Locator, text: string): Promise<void> {
  await cell.click();
  await page.keyboard.type(text);
  await page.keyboard.press('Enter');
  await expect(cell).toHaveText(text);
}

test('Q-QA-5 W06.2 W06.3 W06.4 FM-P-7: products are changed by typing, pasting and for a selection, and saved together',
  async ({ app, context, masterData, page, users }) => {
  await users.signedIn({ ...WRITER, language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const mark = uniqueMark();
  const group = await masterData.productGroup('Baking');
  const products = await threeProducts(masterData, mark);
  const [flour, sugar, yeast] = products;
  const grid = await openTable(page, german, mark);
  const pasted = [[`Fine ${mark}`, `F${mark}`], [`Brown ${mark}`, `B${mark}`]] as const;
  const [minStock, tare] = [2.5, 14];

  const showColumns = (set: string) => german.field('web.grid.sets.label').selectOption({ label: t(set) });

  await test.step('type into cells of the amounts (W06.1, W06.2)', async () => {
    await showColumns('web.products.amounts.title');
    await type(page, await cellOf(german, grid, flour, 'web.products.minStock'), numberIn('de', minStock));
    await type(page, await cellOf(german, grid, yeast, 'web.products.amounts.tareWeight'), numberIn('de', tare));
    await expect(page.getByText(t('web.products.bulk.count', [2, 2]), { exact: true })).toBeVisible();
    await showColumns('web.products.general.title');
  });

  await test.step('paste a block of two rows and two columns (W06.2)', async () => {
    await context.grantPermissions(['clipboard-read', 'clipboard-write']);
    await page.evaluate((text) => navigator.clipboard.writeText(text), pasted.map((row) => row.join('\t')).join('\n'));
    await (await cellOf(german, grid, flour, 'web.products.description')).click();
    await page.keyboard.press('Control+V');
    for (const [index, product] of [flour, sugar].entries()) {
      await expect(await cellOf(german, grid, product, 'web.products.description'))
        .toHaveText(pasted[index]?.[0] ?? '');
      await expect(await cellOf(german, grid, product, 'web.products.labelText')).toHaveText(pasted[index]?.[1] ?? '');
    }
  });

  await test.step('set the product group of a selection (W06.3)', async () => {
    for (const product of [sugar, yeast]) {
      await german.field('web.grid.selectRow', grid, [product.name]).check();
    }
    const form = page.getByRole('form', { name: t('web.grid.set.title'), exact: true });
    await german.field('web.grid.set.field', form).selectOption({ label: t('web.products.group') });
    await german.field('web.grid.set.value', form).selectOption({ label: group.name });
    await german.button('web.grid.set.apply', form).click();
    await expect(await cellOf(german, grid, sugar, 'web.products.group')).toHaveText(group.name);
    await expect(await cellOf(german, grid, yeast, 'web.products.group')).toHaveText(group.name);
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
  const grid = await openTable(page, app, mark);
  const labelText = 'web.products.labelText';
  const [mine, theirs, ofSugar] = [uniqueName('Mine'), uniqueName('Theirs'), uniqueName('Sugar')];
  const cell = await cellOf(app, grid, flour, labelText);

  await test.step('two users change the same field', async () => {
    await type(page, cell, mine);
    await type(page, await cellOf(app, grid, sugar, labelText), ofSugar);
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
  const grid = await openTable(page, app, mark);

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
    await expect(await cellOf(app, grid, flour, 'web.products.labelText')).toHaveText(after);
    await expect(await cellOf(app, grid, sugar, 'web.products.labelText')).toHaveText(ofSugar);
    expect(await new Api(page.request).get(`/products/${flour.id}`)).toMatchObject({ labelText: after });
  });
});
