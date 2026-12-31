import { Api, type Page } from '../support/api';
import { PRODUCT_GROUPS_WAIT_MILLISECONDS } from '../support/exclusive';
import { expect, test } from '../support/test';
import { uniqueBarcode, uniqueMark } from '../support/unique';

const WRITER = { permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'] } as const;

/** Of each test itself, as every test has it; waiting for the product groups comes on top. */
const OWN_TIME_MILLISECONDS = 90_000;
test.describe.configure({ timeout: OWN_TIME_MILLISECONDS + PRODUCT_GROUPS_WAIT_MILLISECONDS });

test('Q-QA-5 W04.2 W04.4: a new product gets a barcode with content and is found again', async ({
  app, masterData, page, t, users,
}) => {
  await users.signedIn(WRITER);
  const [gram, pack, group, location, store] = await Promise.all([
    masterData.unit('Gram', 'WEIGHT'), masterData.unit('Pack', 'PACKAGE'), masterData.productGroup('Pulses'),
    masterData.location('Pantry'), masterData.store('Corner shop'),
  ]);
  const mark = uniqueMark();
  const name = `Lentils ${mark}`;
  const barcode = uniqueBarcode();
  const other = await masterData.product(`Rice ${mark}`, gram);
  const field = (key: string) => page.getByLabel(t(key), { exact: true });

  await test.step('create the product (W04.2)', async () => {
    await page.goto('/');
    await app.navigationLink('web.nav.products').click();
    await page.getByRole('button', { name: t('web.products.new'), exact: true }).click();
    await field('web.products.name').fill(name);
    await field('web.products.group').selectOption({ label: group.name });
    await field('web.products.storage.defaultLocation').selectOption({ label: location.name });
    await field('web.products.amounts.stockUnit').selectOption({ label: gram.name });
    await field('web.products.amounts.purchaseUnit').selectOption({ label: pack.name });
    await field('web.products.store').selectOption({ label: store.name });
    await page.getByRole('button', { name: t('web.form.save'), exact: true }).click();
    await expect(app.heading(name)).toBeVisible();
  });

  await test.step('add the barcode (W04.4)', async () => {
    await page.getByRole('tab', { name: t('web.products.tab.barcodes') }).click();
    await page.getByRole('button', { name: t('web.products.barcodes.add'), exact: true }).click();
    const dialog = page.getByRole('dialog', { name: t('web.products.barcodes.newTitle', [name]), exact: true });
    const entry = (key: string) => dialog.getByLabel(t(key), { exact: true });
    await entry('web.products.barcodes.code').fill(barcode);
    await entry('web.products.barcodes.amount').fill('500');
    await entry('web.products.barcodes.unit').selectOption({ label: gram.name });
    await entry('web.products.barcodes.store').selectOption({ label: store.name });
    await dialog.getByRole('button', { name: t('web.form.save'), exact: true }).click();
    await expect(dialog).toBeHidden();
  });

  await test.step('see the barcode and its conversion (W04.1, W04.4)', async () => {
    const row = page.getByRole('region', { name: t('web.products.tab.barcodes'), exact: true })
      .getByRole('row').filter({ has: page.getByRole('rowheader', { name: barcode, exact: true }) });
    const content = `500 ${gram.abbreviation}`;
    await expect(row.getByRole('cell', { name: content, exact: true })).toBeVisible();
    await expect(row.getByRole('cell', {
      name: t('web.units.conversions.equation', [`1 ${pack.name}`, content]), exact: true })).toBeVisible();
    await expect(row.getByRole('cell', { name: store.name, exact: true })).toBeVisible();
    await expect(page.getByRole('tab', { name: `${t('web.products.tab.barcodes')} (1)`, exact: true })).toBeVisible();
  });

  await test.step('find the product in the list (W00.6)', async () => {
    await app.navigationLink('web.nav.products').click();
    const filters = page.getByRole('search');
    await filters.getByLabel(t('web.products.search'), { exact: true }).fill(mark);
    const products = page.getByRole('region', { name: t('web.products.title'), exact: true });
    await expect(products.getByRole('rowheader')).toHaveText([name, other.name]);
    await filters.getByLabel(t('web.products.group'), { exact: true }).selectOption({ label: group.name });
    await expect(products.getByRole('rowheader')).toHaveText([name]);
    await products.getByRole('link', { name, exact: true }).click();
    await expect(app.heading(name)).toBeVisible();
  });

  await test.step('see every field as it was entered (W04.2)', async () => {
    await expect(field('web.products.name')).toHaveValue(name);
    await expect(field('web.products.group')).toHaveValue(String(group.id));
    await expect(field('web.products.storage.defaultLocation')).toHaveValue(String(location.id));
    await expect(field('web.products.amounts.stockUnit')).toHaveValue(String(gram.id));
    await expect(field('web.products.amounts.purchaseUnit')).toHaveValue(String(pack.id));
    await expect(field('web.products.store')).toHaveValue(String(store.id));
  });

  const api = new Api(page.request);
  const found = await api.get<{ product: { id: number } }>(`/barcodes/${barcode}`);
  expect(found).toMatchObject({ barcode, amount: 500, unit: { id: gram.id }, product: { name } });
  expect(await api.get(`/products/${found.product.id}`)).toMatchObject({ name, productGroup: { id: group.id },
    defaultLocation: { id: location.id }, defaultStore: { id: store.id }, stockUnit: { id: gram.id },
    purchaseUnit: { id: pack.id } });
  const { content: barcodes } = await api.get<Page<unknown>>(`/products/${found.product.id}/barcodes`);
  expect(barcodes).toMatchObject([{ barcode, amount: 500, unit: { id: gram.id }, store: { id: store.id } }]);
});

test('Q-QA-5 W04.4: a barcode of another product is refused and names its owner', async ({
  masterData, page, t, users,
}) => {
  await users.signedIn(WRITER);
  const piece = await masterData.unit('Piece', 'COUNT');
  const mark = uniqueMark();
  const barcode = uniqueBarcode();
  const owner = await masterData.product(`Owner ${mark}`, piece);
  const product = await masterData.product(`Second ${mark}`, piece);
  await masterData.barcode(owner, barcode);

  await page.goto(`/products/${product.id}?tab=barcodes`);
  await page.getByRole('button', { name: t('web.products.barcodes.add'), exact: true }).click();
  const dialog = page.getByRole('dialog', { name: t('web.products.barcodes.newTitle', [product.name]), exact: true });
  const code = dialog.getByLabel(t('web.products.barcodes.code'), { exact: true });
  await code.fill(barcode);
  await dialog.getByRole('button', { name: t('web.form.save'), exact: true }).click();

  await expect(dialog.getByRole('link', { name: t('web.products.barcodes.toOwner', [owner.name]), exact: true }))
    .toBeVisible();
  await expect(dialog.getByText(t('server.validation.BARCODE_NOT_UNIQUE'), { exact: true })).toBeVisible();
  await expect(code).toHaveAttribute('aria-invalid', 'true');
});
