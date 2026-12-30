import type { Locator } from '@playwright/test';
import { Api, type Page } from '../support/api';
import { numberIn } from '../support/formats';
import type { NamedRecord } from '../support/masterData';
import {
  BarcodeProviders, barcodeUnknownToService, lentilsOfService, oatDrinkOfService, PRODUCT_SERVICE,
} from '../support/productService';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const WRITER = { permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'] } as const;

test('Q-QA-5 W05.1 W05.3 FM-P-4 FM-P-5 FM-NU-3: a product by its barcode, with nutrition values, content and picture',
  async ({ app, masterData, page, users }) => {
  await users.signedIn({ ...WRITER, language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const [gram, pack] = await Promise.all([masterData.shippedUnit('GRAM'), masterData.shippedUnit('PACKAGE')]);
  const { barcode, title: name, brand, nutrients, page: productPage } = lentilsOfService();
  const correctedEnergy = 339.5;
  const fromSearch = t('web.lookup.mark.lookup');
  const aboutKilojoules = t('web.products.nutrition.energyKjAfterSaving');
  const energy = german.field('web.products.nutrition.energyKcal');
  const energyField = 'energyKcal';
  const corrected = { ...nutrients, [energyField]: correctedEnergy };
  const others = Object.keys(nutrients).filter((nutrient) => nutrient !== energyField);
  const nutrientField = (nutrient: string) => german.field(`web.products.nutrition.${nutrient}`);

  async function expectNutrition(values: typeof nutrients): Promise<void> {
    for (const [nutrient, value] of Object.entries(values)) {
      await expect(nutrientField(nutrient)).toHaveValue(numberIn('de', value));
    }
  }

  async function expectOthersMarked(): Promise<void> {
    for (const nutrient of others) {
      await expect(nutrientField(nutrient)).toHaveAccessibleDescription(fromSearch);
    }
  }

  await test.step('search for the barcode (W05.1)', async () => {
    await page.goto('/products');
    await german.button('web.products.new').click();
    await german.field('web.products.barcodes.code').fill(barcode);
    await german.button('web.lookup.search').click();
    await expect(page.getByText(t('web.lookup.result.found', [name, PRODUCT_SERVICE.name]), { exact: true }))
      .toBeVisible();
  });

  await test.step('the fields hold what the service said and are marked (W05.1, FM-BC-2)', async () => {
    const filled = ['web.products.name', 'web.products.description', 'web.products.nutrition.title',
      'web.products.barcodes.content'];
    await expect(page.getByText(t('web.lookup.result.filled', [filled.map((key) => t(key)).join(', ')]),
      { exact: true })).toBeVisible();
    await expect(german.field('web.products.name')).toHaveValue(name);
    await expect(german.field('web.products.name')).toHaveAccessibleDescription(fromSearch);
    await expect(german.field('web.products.description')).toHaveValue(brand);
    await german.button('web.lookup.nutrition.show').click();
    await expectNutrition(nutrients);
    await expect(energy).toHaveAccessibleDescription(`${fromSearch} · ${aboutKilojoules}`);
    await expectOthersMarked();
    await expect(german.field('web.products.barcodes.amount')).toHaveValue(numberIn('de', 500));
    await expect(german.field('web.products.barcodes.unit')).toHaveValue(String(gram.id));
  });

  await test.step('correct a value, choose the units and save (W05.2, W05.3)', async () => {
    await energy.fill(numberIn('de', correctedEnergy));
    await expect(energy).toHaveAccessibleDescription(aboutKilojoules);
    await expectOthersMarked();
    await german.field('web.products.amounts.stockUnit').selectOption({ label: gram.name });
    await german.field('web.products.amounts.purchaseUnit').selectOption({ label: pack.name });
    await expect(page.getByText(t('web.lookup.package.conversion',
      [t('web.units.conversions.equation', [`1 ${pack.name}`, `500 ${gram.abbreviation}`])]), { exact: true }))
      .toBeVisible();
    await german.field('web.lookup.picture.take', page, [PRODUCT_SERVICE.name]).check();
    await german.button('web.form.save').click();
    await expect(german.heading(name)).toBeVisible();
  });

  await test.step('the product shows nutrition values, picture and origin (W04.2, D34 b)', async () => {
    await expect(german.field('web.products.name')).toHaveValue(name);
    await expectNutrition(corrected);
    await german.expectPicture(t('web.products.picture.alt', [name]));
    const origins = german.region('web.products.sources.title').getByRole('listitem');
    await expect(origins).toHaveCount(2);
    for (const [index, part] of ['DATA', 'PICTURE'].entries()) {
      await expect(origins.nth(index)).toContainText(`${t(`common.enum.LookupPart.${part}`)}: ${PRODUCT_SERVICE.name}`);
      await expect(origins.nth(index)).toContainText(barcode);
    }
    await expect(origins.first().getByRole('link', { name: t('web.lookup.source.page', [PRODUCT_SERVICE.name]) }))
      .toHaveAttribute('href', productPage);
  });

  await test.step('the barcode has its content and conversion (W04.4, FM-P-4)', async () => {
    await german.tab('web.products.tab.barcodes').click();
    const row = german.row(barcode, german.region('web.products.tab.barcodes'));
    const content = `500 ${gram.abbreviation}`;
    await expect(row.getByRole('cell', { name: content, exact: true })).toBeVisible();
    await expect(row.getByRole('cell', {
      name: t('web.units.conversions.equation', [`1 ${pack.name}`, content]), exact: true })).toBeVisible();
  });

  const { product } = await new Api(page.request).get<{ product: NamedRecord }>(`/barcodes/${barcode}`);
  expect(await new Api(page.request).get(`/products/${product.id}`)).toMatchObject({ name, description: brand,
    nutrition: { ...corrected, refAmount: 100, refUnit: { id: gram.id } } });
});

test('Q-QA-5 W05.5 FM-BC-3: "Save & next" goes on with the next barcode, also one no service knows', async ({
  app, masterData, page, t, users,
}) => {
  await users.signedIn(WRITER);
  const [millilitre, litre] = await Promise.all([
    masterData.shippedUnit('MILLILITRE'), masterData.shippedUnit('LITRE')]);
  const { barcode, title: name, brand, nutrients } = oatDrinkOfService();
  const unknown = barcodeUnknownToService();
  const typed = uniqueName('Home-made broth');
  const code = app.field('web.products.barcodes.code');

  await test.step('create the first product and stay (W05.5)', async () => {
    await page.goto('/products/new');
    await code.fill(barcode);
    await app.button('web.lookup.search').click();
    await expect(app.field('web.products.name')).toHaveValue(name);
    await app.field('web.products.amounts.stockUnit').selectOption({ label: millilitre.name });
    await app.button('web.lookup.saveNext').click();
    await expect(page.getByText(t('web.lookup.created', [name]), { exact: true })).toBeVisible();
    await expect(code).toHaveValue('');
    await expect(code).toBeFocused();
    await expect(app.field('web.products.name')).toHaveValue('');
  });

  await test.step('nobody knows the next barcode: the user fills in the fields (W05.1, FM-BC-3)', async () => {
    await code.fill(unknown);
    await app.button('web.lookup.search').click();
    await expect(page.getByText(t('web.lookup.result.notFound'), { exact: true })).toBeVisible();
    const attempts = page.getByRole('list', { name: t('web.lookup.attempts'), exact: true }).getByRole('listitem');
    await expect(attempts)
      .toHaveText([t('web.lookup.attempt', [PRODUCT_SERVICE.name, t('common.enum.AttemptResult.NOT_FOUND')])]);
    await app.field('web.products.name').fill(typed);
    await app.field('web.products.amounts.stockUnit').selectOption({ label: litre.name });
    await app.button('web.form.save').click();
    await expect(app.heading(typed)).toBeVisible();
    await expect(app.region('web.products.sources.title')).toHaveCount(0);
  });

  const api = new Api(page.request);
  const found = await api.get<{ product: NamedRecord }>(`/barcodes/${barcode}`);
  expect(found).toMatchObject({ product: { name }, amount: 1, unit: { id: litre.id } });
  expect(await api.get(`/products/${found.product.id}`)).toMatchObject({ description: brand,
    nutrition: { ...nutrients, refAmount: 100, refUnit: { id: millilitre.id } } });
  const byHand = await api.get<{ product: NamedRecord }>(`/barcodes/${unknown}`);
  expect(byHand).toMatchObject({ product: { name: typed } });
  const sources = await api.get<Page<unknown>>(`/products/${byHand.product.id}/lookup-sources`);
  expect(sources.content).toEqual([]);
});

test('Q-QA-5 W23.3 FM-BC-6: an administrator describes a service and tries it with a barcode', async ({
  administrator, app, masterData, page, t, users,
}) => {
  await users.signedIn({ permissions: ['SETTINGS_ADMIN'] });
  const gram = await masterData.shippedUnit('GRAM');
  const article = lentilsOfService();
  const service = uniqueName('Own service');
  const [name, content] = [
    { lookupField: 'NAME', path: '$.product.title' }, { lookupField: 'CONTENT', path: '$.product.size' }];

  async function fillPath(dialog: Locator, position: number, { lookupField, path }: typeof name): Promise<void> {
    const row = dialog.getByRole('group', { name: t('web.barcodeSettings.paths.row', [position]), exact: true });
    await app.field('web.barcodeSettings.paths.field', row)
      .selectOption({ label: t(`common.enum.LookupField.${lookupField}`) });
    await app.field('web.barcodeSettings.paths.path', row).fill(path);
  }

  await test.step('describe the service, not asked yet (FM-BC-6)', async () => {
    await page.goto('/settings/barcode');
    await app.button('web.barcodeSettings.new').click();
    const dialog = app.dialog('web.barcodeSettings.new');
    await app.field('web.barcodeSettings.service.name', dialog).fill(service);
    await app.field('web.barcodeSettings.service.active', dialog).uncheck();
    await app.field('web.barcodeSettings.service.address', dialog).fill(PRODUCT_SERVICE.address);
    // The path for the name is there already: it is required.
    await fillPath(dialog, 1, name);
    await app.button('web.barcodeSettings.paths.add', dialog).click();
    await fillPath(dialog, 2, content);
    await app.button('web.record.create', dialog).click();
    await expect(dialog).toBeHidden();
  });

  await test.step('"Test with barcode" shows the raw answer beside what was read from it (W23.3)', async () => {
    await app.button('web.barcodeSettings.startTest').click();
    const dialog = app.dialog('web.barcodeSettings.test.title', [service]);
    await app.field('web.barcodeSettings.test.barcode', dialog).fill(article.barcode);
    await app.button('web.barcodeSettings.test.start', dialog).click();
    const values = dialog.getByRole('region', { name: t('web.barcodeSettings.test.values'), exact: true });
    await expect(values.getByRole('definition')).toHaveText([article.title, article.size]);
    const suggestion = dialog.getByRole('region', { name: t('web.barcodeSettings.test.suggestion'), exact: true });
    await expect(suggestion.getByRole('definition').filter({ hasText: article.title })).toBeVisible();
    await expect(suggestion.getByRole('definition').getByText(`500 ${gram.abbreviation}`, { exact: true }))
      .toHaveCount(2);
    await expect(app.region('web.barcodeSettings.test.raw').last()).toContainText(article.barcode);
  });

  const stored = (await new BarcodeProviders(administrator).list()).find((provider) => provider.name === service);
  expect(stored).toMatchObject({ active: false, address: PRODUCT_SERVICE.address, paths: [name, content] });
});
