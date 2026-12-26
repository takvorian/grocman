import type { Page } from '@playwright/test';
import { Api } from '../support/api';
import { readPdf, type PdfPage } from '../support/pdf';
import { expect, test } from '../support/test';
import { uniqueMark } from '../support/unique';

const PDF_TYPE = 'application/pdf';
/** How long the new tab may take to show the file. */
const TAB_TIMEOUT = 20_000;
/** A4 in points. */
const A4 = { width: 595.28, height: 841.89 };
const POINT_TOLERANCE = 0.1;
/** Everything the application places: exact, but for the rounding of the preview to 0.001 mm. */
const PLACE_TOLERANCE = 0.05;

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
  qrSize: number;
}

/** What the application says about the inside of a label, in millimetres from its upper left corner. */
interface Preview {
  codeY: number;
  codeSize: number;
  sheets: { labels: { position: number; lines: { baseline: number }[] }[] }[];
}

/** A label that must be on a sheet: its number, counted from 1 in rows, and its text. */
interface ExpectedLabel {
  position: number;
  text: string;
}

/** The file as the server sends it, which is also the one behind the address the new tab shows (W27.4). */
async function createdPdf(page: Page, create: () => Promise<void>): Promise<{ address: string; pages: PdfPage[] }> {
  const answer = page.waitForResponse((response) => response.headers()['content-type']?.startsWith(PDF_TYPE) === true);
  const address = page.waitForEvent('popup').then(addressShownIn);
  await create();
  const file = await (await answer).body();
  const shown = await address;
  expect(shown).toMatch(/^blob:/);
  expect((await contentBehind(page, shown)).equals(file), 'the new tab shows the PDF of the server').toBe(true);
  return { address: shown, pages: await readPdf(file) };
}

/**
 * What stands behind a `blob:` address. Every page of the application's origin can read it, but the application forbids
 * its own pages to fetch one (Content-Security-Policy), so an empty page at the same origin does, answered by the test.
 */
async function contentBehind(page: Page, address: string): Promise<Buffer> {
  const reader = await page.context().newPage();
  try {
    await reader.route('**/*', (route) => route.fulfill({ contentType: 'text/html', body: '' }));
    await reader.goto('/');
    return Buffer.from(await reader.evaluate(async (url) => [...await (await fetch(url)).bytes()], address));
  } finally {
    await reader.close();
  }
}

/** A browser without a viewer for PDFs, as the headless one, saves what its tab is told to show. */
function addressShownIn(tab: Page): Promise<string> {
  return Promise.any([
    tab.waitForEvent('download', { timeout: TAB_TIMEOUT }).then((download) => download.url()),
    tab.waitForURL(/^blob:/, { timeout: TAB_TIMEOUT }).then(() => tab.url()),
  ]).catch(() => tab.url());
}

function expectAt(actual: number, expected: number, what: string): void {
  expect(Math.abs(actual - expected), `${what}: ${actual} mm, expected ${expected} mm`).toBeLessThan(PLACE_TOLERANCE);
}

/**
 * Every label stands where the format puts it on the sheet: nothing is compared with another label of the same file, so
 * a sheet with wrong margins fails like one of the wrong scale. Heights inside a label are those of the preview.
 */
function expectLabels(
  { texts, shapes: codes }: PdfPage, labels: readonly ExpectedLabel[], format: LabelFormat, preview: Preview,
): void {
  expect(texts.map(({ text }) => text)).toEqual(labels.map(({ text }) => text));
  expect(codes).toHaveLength(labels.length);
  const baseline = preview.sheets[0]?.labels[0]?.lines[0]?.baseline ?? NaN;
  for (const [index, { position }] of labels.entries()) {
    const labelLeft = format.marginLeft
      + ((position - 1) % format.columns) * (format.labelWidth + format.gapHorizontal);
    const labelTop = format.marginTop
      + Math.floor((position - 1) / format.columns) * (format.labelHeight + format.gapVertical);
    const labelCentre = labelLeft + format.labelWidth / 2;
    const [text, code] = [texts[index], codes[index]] as [PdfPage['texts'][number], PdfPage['shapes'][number]];
    expectAt(text.left + text.width / 2, labelCentre, `label ${position}, centre of the text`);
    expectAt(text.baseline, labelTop + baseline, `label ${position}, baseline of the text`);
    expectAt(code.width, format.qrSize, `label ${position}, width of the code`);
    expectAt(code.height, format.qrSize, `label ${position}, height of the code`);
    expectAt(code.left + code.width / 2, labelCentre, `label ${position}, centre of the code`);
    expectAt(code.top, labelTop + preview.codeY, `label ${position}, upper edge of the code`);
  }
}

/** The outlines of the codes that belong to a text, each once. */
function codesOf(text: string, pages: readonly PdfPage[]): string[] {
  return [...new Set(pages.flatMap(({ texts, shapes }) => shapes.filter((_, index) => texts[index]?.text === text)
    .map(({ outline }) => outline)))];
}

const labelsFrom = (first: number, count: number, text: string): ExpectedLabel[] =>
  Array.from({ length: count }, (_, index) => ({ position: first + index, text }));

test('Q-QA-5 W27.1 W27.4 FM-QR-3 FM-QR-5 FM-QR-6: a sheet of labels becomes a PDF true to scale', async ({
  app, administrator, masterData, page, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const gram = await masterData.unit('Gram', 'WEIGHT');
  const mark = uniqueMark();
  const [lentils, rice] = [
    { name: `Lentils ${mark}`, labelText: `L${mark}` }, { name: `Rice ${mark}`, labelText: `R${mark}` }];
  const products = await Promise.all([lentils, rice]
    .map(({ name, labelText }) => masterData.product(name, gram, { labelText })));
  // The shipped format carries the name the installation gave it, in its own language.
  const formatName = app.t('common.labelFormat.A4_70_X_37');
  const format = (await administrator.getAll<LabelFormat>('/label-formats'))
    .find(({ name }) => name === formatName) as LabelFormat;
  const perSheet = format.columns * format.rows;
  const start = 5;
  const riceCopies = 25;
  const total = riceCopies + 1;
  const onFirstSheet = perSheet - start + 1;
  const heading = (products: number, labels: number) => page.getByRole('heading',
    { name: t('web.labels.list.heading', [products, labels]), exact: true });
  const createPdf = () => createdPdf(page, () => german.button('web.labels.pdf.create').click());

  await test.step('"Print label" of a product puts it on the print list (W04.8)', async () => {
    await page.goto(`/products/${products[0]?.id}?tab=qrCode`);
    await german.expectPicture(t('web.products.qrCode.alt', [lentils.name]));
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
    await expect(page.getByText(t('web.labels.sheet.summary', [1, onFirstSheet, start - 1, 0]), { exact: true }))
      .toBeVisible();
    const places = page.getByRole('group', { name: t('web.labels.sheet.chooseStart'), exact: true })
      .getByRole('button');
    await expect(places).toHaveCount(perSheet);
    await expect(places.nth(start - 2)).toHaveAccessibleName(t('web.labels.sheet.placeSkipped', [start - 1, 2, 1]));
    await expect(places.nth(start - 1)).toHaveAttribute('aria-pressed', 'true');
    await expect(places.nth(start - 1)).toHaveAccessibleName(
      t('web.labels.sheet.placeLabel', [start, 2, 2, lentils.name, lentils.labelText]));
  });

  await test.step('the PDF has the size of the sheet, and every label its place (W27.4, FM-QR-3)', async () => {
    const { address, pages } = await createPdf();
    await expect(page.getByRole('link', { name: t('web.labels.pdf.link') })).toHaveAttribute('href', address);
    expect(pages).toHaveLength(2);
    for (const { width, height } of pages) {
      expect(Math.abs(width - A4.width), `width ${width}`).toBeLessThan(POINT_TOLERANCE);
      expect(Math.abs(height - A4.height), `height ${height}`).toBeLessThan(POINT_TOLERANCE);
    }
    const preview = await administrator.post<Preview>('/labels?preview=true', {
      formatId: format.id, startPosition: start,
      items: products.map(({ id }) => ({ productId: id, copies: 1 })) });
    const [one, two] = pages as [PdfPage, PdfPage];
    expectLabels(one, [{ position: start, text: lentils.labelText },
      ...labelsFrom(start + 1, onFirstSheet - 1, rice.labelText)], format, preview);
    expectLabels(two, labelsFrom(1, total - onFirstSheet, rice.labelText), format, preview);
    const [codeOfLentils, codeOfRice] = [codesOf(lentils.labelText, pages), codesOf(rice.labelText, pages)];
    expect([codeOfLentils.length, codeOfRice.length], 'one code per product').toEqual([1, 1]);
    expect(codeOfLentils).not.toEqual(codeOfRice);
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
