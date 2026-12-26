import type { Page } from '@playwright/test';
import { Api } from '../support/api';
import { readPdf, type PdfPage } from '../support/pdf';
import { expect, test } from '../support/test';
import { uniqueMark } from '../support/unique';

const PDF_TYPE = 'application/pdf';
/** A4 in points. */
const A4 = { width: 595.28, height: 841.89 };
const POINT_TOLERANCE = 0.1;
const MILLIMETRE_TOLERANCE = 0.05;

interface LabelFormat {
  id: number;
  name: string;
  columns: number;
  rows: number;
  labelWidth: number;
  labelHeight: number;
  marginLeft: number;
  marginTop: number;
  gapHorizontal: number;
  gapVertical: number;
}

/** The file as the browser gets it: the answer to the request the button sends. */
async function createdPdf(page: Page, create: () => Promise<void>): Promise<PdfPage[]> {
  const answer = page.waitForResponse((response) => response.headers()['content-type']?.startsWith(PDF_TYPE) === true);
  await create();
  return await readPdf(await (await answer).body());
}

/**
 * On which labels of a sheet, counted from 1 in rows, a text stands. The same text begins at the same place of every
 * label, so any two are apart by exactly what the format says: a sheet drawn too large or too small fails here.
 */
function labelsWith(text: string, { texts }: PdfPage, format: LabelFormat): number[] {
  const across = format.labelWidth + format.gapHorizontal;
  const down = format.labelHeight + format.gapVertical;
  const places = texts.filter((placed) => placed.text === text).map(({ left, top }) => {
    const [x, y] = [left - format.marginLeft, top - format.marginTop];
    const [column, row] = [Math.floor(x / across), Math.floor(y / down)];
    return { label: row * format.columns + column + 1, x: x - column * across, y: y - row * down };
  });
  for (const { label, x, y } of places) {
    expect(Math.abs(x - (places[0]?.x ?? 0)), `${text} on label ${label}, across`).toBeLessThan(MILLIMETRE_TOLERANCE);
    expect(Math.abs(y - (places[0]?.y ?? 0)), `${text} on label ${label}, down`).toBeLessThan(MILLIMETRE_TOLERANCE);
  }
  return places.map(({ label }) => label).sort((one, other) => one - other);
}

const from = (first: number, count: number): number[] => Array.from({ length: count }, (_, index) => first + index);

test('Q-QA-5 W27.1 W27.4 FM-QR-3 FM-QR-5: a sheet of labels becomes a PDF true to scale', async ({ app, administrator, masterData, page, users }) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const gram = await masterData.unit('Gram', 'WEIGHT');
  const mark = uniqueMark();
  const [lentils, rice] = [{ name: `Lentils ${mark}`, labelText: `L${mark}` }, { name: `Rice ${mark}`, labelText: `R${mark}` }];
  const [first] = await Promise.all([lentils, rice].map(({ name, labelText }) => masterData.product(name, gram, { labelText })));
  // The shipped format carries the name the installation gave it, in its own language.
  const formatName = app.t('common.labelFormat.A4_70_X_37');
  const format = (await administrator.getAll<LabelFormat>('/label-formats')).find(({ name }) => name === formatName) as LabelFormat;
  const perSheet = format.columns * format.rows;
  const start = 5;
  const riceCopies = 25;
  const total = riceCopies + 1;
  const onFirstSheet = perSheet - start + 1;
  const heading = (products: number, labels: number) => page.getByRole('heading',
    { name: t('web.labels.list.heading', [products, labels]), exact: true });
  const createPdf = () => createdPdf(page, () => german.button('web.labels.pdf.create').click());

  await test.step('"Print label" of a product puts it on the print list (W04.8)', async () => {
    await page.goto(`/products/${first?.id}?tab=qrCode`);
    await expect(page.getByRole('img', { name: t('web.products.qrCode.alt', [lentils.name]), exact: true })).toBeVisible();
    await german.button('web.products.qrCode.print').click();
    await expect(german.heading(t('web.labels.title'))).toBeVisible();
    await expect(heading(1, 1)).toBeVisible();
    await expect(german.row(lentils.name)).toBeVisible();
  });

  await test.step('search a product and add more labels of it (W27.1)', async () => {
    await german.field('web.labels.add.search').fill(rice.name);
    await german.button('web.labels.add.submit').click();
    await page.getByRole('button', { name: t('web.labels.add.oneOf', [rice.name]), exact: true }).click();
    const copies = german.field('web.labels.list.copiesOf', page, [rice.name]);
    await copies.fill(String(riceCopies));
    await copies.press('Enter');
    await expect(heading(2, total)).toBeVisible();
  });

  await test.step('choose format and first free label; the preview follows (W27.2, W27.3)', async () => {
    await german.field('web.labels.format.choice').selectOption({ label: formatName });
    await german.field('web.labels.format.start').fill(String(start));
    await expect(page.getByText(t('web.labels.sheet.needed', [total, 2]), { exact: true })).toBeVisible();
    await expect(page.getByText(t('web.labels.sheet.summary', [1, onFirstSheet, start - 1, 0]), { exact: true })).toBeVisible();
    const places = page.getByRole('group', { name: t('web.labels.sheet.chooseStart'), exact: true }).getByRole('button');
    await expect(places).toHaveCount(perSheet);
    await expect(places.nth(start - 2)).toHaveAccessibleName(t('web.labels.sheet.placeSkipped', [start - 1, 2, 1]));
    await expect(places.nth(start - 1)).toHaveAttribute('aria-pressed', 'true');
    await expect(places.nth(start - 1)).toHaveAccessibleName(
      t('web.labels.sheet.placeLabel', [start, 2, 2, lentils.name, lentils.labelText]));
  });

  await test.step('the PDF has the size of the sheet, and every label its place (W27.4, FM-QR-3)', async () => {
    const pages = await createPdf();
    expect(pages).toHaveLength(2);
    for (const { width, height } of pages) {
      expect(Math.abs(width - A4.width), `width ${width}`).toBeLessThan(POINT_TOLERANCE);
      expect(Math.abs(height - A4.height), `height ${height}`).toBeLessThan(POINT_TOLERANCE);
    }
    const [one, two] = pages as [PdfPage, PdfPage];
    expect(labelsWith(lentils.labelText, one, format)).toEqual([start]);
    expect(labelsWith(rice.labelText, one, format)).toEqual(from(start + 1, onFirstSheet - 1));
    expect(labelsWith(lentils.labelText, two, format)).toEqual([]);
    expect(labelsWith(rice.labelText, two, format)).toEqual(from(1, total - onFirstSheet));
  });

  await test.step('the list is kept or emptied, as the user says (W27.6)', async () => {
    const question = page.getByRole('alertdialog', { name: t('web.labels.printed.title'), exact: true });
    await german.button('web.labels.clear.keep', question).click();
    await expect(question).toBeHidden();
    await expect(heading(2, total)).toBeVisible();

    await createPdf();
    await german.button('web.labels.clear.confirm', question).click();
    await expect(heading(0, 0)).toBeVisible();
    expect(await new Api(page.request).get('/labels/print-list')).toMatchObject({ entries: [], totalLabels: 0 });
  });
});
