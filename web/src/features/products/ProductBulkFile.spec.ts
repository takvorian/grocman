import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { screen, within } from '@testing-library/vue';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { downloadBlob } from '@/shared/list/csv';
import { settle } from '@/test/app';
import { pageHas } from '@/test/events';
import { problemResponse } from '@/test/fakeServer';
import { expectReady, holdAnswers } from '@/test/pageActions';
import {
  checkFile, chooseFile, dialog, gridCell, importRows, rowsShown, said, shownIn,
} from '@/test/products/bulkPages';
import { enableUploads } from '@/test/uploads';
import { FILE_COLUMNS } from '@/test/products/importServer';
import { button, expectFocusOnPage, renderProducts, type ProductPageOptions } from '@/test/products/productPages';
import { completeProducts, PRODUCTS_PATH, type StoredProduct } from '@/test/products/productsServer';
import { simulateKeys } from '@/test/products/scannerKeys';
import { headerOf } from './bulkTransfer';
import { COLUMN_SETS } from './bulkProducts';

vi.mock('@/shared/list/csv', async (original) => ({ ...await original<object>(), downloadBlob: vi.fn() }));

const EXPORT_PATH = `${PRODUCTS_PATH}/export`;
const IMPORT_PATH = `${PRODUCTS_PATH}/import`;
const CONTRACT = resolve(process.cwd(), '../backend/openapi/openapi.json');
const HEAD = ['name', 'tareWeight'];

/** The keys here are those of a person: as fast as a test sends them they would be a scan (W04.4). */
const keys = simulateKeys();
beforeEach(() => {
  keys.likePerson();
  vi.mocked(downloadBlob).mockClear();
});

/** The button at the end of a dialog, not the cross in its head. */
const closeAtTheEnd = async (name: RegExp): Promise<HTMLElement> => within(await dialog()).getAllByRole('button', { name }).at(-1) as HTMLElement;

async function renderBulk(options: ProductPageOptions = {}) {
  const app = await renderProducts('/products/bulk', options);
  await rowsShown();
  const stored = (name: string) => app.state.products.find((product) => product.name === name) as StoredProduct;
  const imports = () => app.server.requestsTo('POST', IMPORT_PATH).map(({ url }) => new URL(url).searchParams.get('dryRun') === 'true');
  const allColumns = () => app.user.selectOptions(screen.getByLabelText(options.german === true ? 'Spaltenauswahl' : 'Column set'),
    options.german === true ? 'Alle Felder' : 'All fields');
  return { ...app, stored, imports, allColumns,
    start: async () => {
      await app.user.click(button('Import'));
      await settle();
    } };
}

/** The file the page offered last. */
async function downloaded(): Promise<{ name: string; bytes: Uint8Array; text: string }> {
  await vi.waitFor(() => expect(downloadBlob).toHaveBeenCalled());
  const [name = '', file] = vi.mocked(downloadBlob).mock.calls.at(-1) ?? [];
  const bytes = new Uint8Array(await (file as Blob).arrayBuffer());
  return { name, bytes, text: new TextDecoder('utf-8', { ignoreBOM: true }).decode(bytes) };
}

describe('the CSV file of products: export (W06.5)', () => {
  it('W06.5: the server writes what search, filters and order of the table find; the file keeps its byte-order mark', async () => {
    const { user, server } = await renderBulk();
    await user.click(within(screen.getByRole('columnheader', { name: /^Name/ })).getByRole('button')); // descending
    await user.type(screen.getByLabelText('Search name'), 'l');
    await pageHas(() => screen.queryByRole('rowheader', { name: 'Gouda' }) === null || undefined);
    await user.click(button('Export CSV'));
    expect(await dialog()).toHaveTextContent('Products that the search and the filters find now: 3');
    expect(await dialog()).not.toHaveTextContent('Your open changes are not in the file');
    await user.click(button('Download'));
    const { name, bytes, text } = await downloaded();
    expect(name).toMatch(/^Products-\d{4}-\d{2}-\d{2}\.csv$/);
    expect([...bytes.slice(0, 3)]).toEqual([0xef, 0xbb, 0xbf]);
    expect(text.split('\r\n').slice(1, -1).map((line) => line.split(',')[1])).toEqual(['Salt', 'Milk', 'Flour']);
    const [asked] = server.requestsTo('GET', EXPORT_PATH);
    expect(Object.fromEntries(new URL(asked?.url ?? '').searchParams)).toEqual({ q: 'l', sort: 'name,desc' });
    await pageHas(() => document.querySelector('[role="dialog"]') === null || undefined);
    await expectFocusOnPage();
    expect(button('Export CSV')).toHaveFocus();
  });

  it('W06.5: before the list has answered there is no export', async () => {
    const held = holdAnswers('GET', PRODUCTS_PATH);
    const shown = renderBulk({ before: held.before });
    await pageHas(() => screen.queryByRole('button', { name: 'Export CSV' }) ?? undefined);
    expect(button('Export CSV')).toBeDisabled();
    held.open();
    await shown;
    expectReady(button('Export CSV'));
  });

  it('W06.5: number and file belong to the rows the table shows, also when a later search got no answer', async () => {
    const { user, server } = await renderBulk();
    server.on('GET', PRODUCTS_PATH, () => problemResponse(422, 'REFUSED', 'Not now.'));
    await user.type(screen.getByLabelText('Search name'), 'l');
    await vi.waitFor(() => expect(server.requestsTo('GET', PRODUCTS_PATH).at(-1)?.url).toContain('q=l'));
    await settle();
    await user.click(button('Export CSV'));
    expect(await dialog()).toHaveTextContent('Products that the search and the filters find now: 6');
    await user.click(button('Download'));
    await vi.waitFor(() => expect(server.requestsTo('GET', EXPORT_PATH)).toHaveLength(1));
    expect(Object.fromEntries(new URL(server.requestsTo('GET', EXPORT_PATH)[0]?.url ?? '').searchParams)).toEqual({ sort: 'name,asc' });
  });

  it('W06.5: open changes are not in the file, which is said beforehand; they stay open', async () => {
    const { user } = await renderBulk();
    await user.click(gridCell('Milk', 'Description'));
    await user.keyboard('New{Enter}');
    await user.click(button('Export CSV'));
    expect(await dialog()).toHaveTextContent('Your open changes are not in the file: it has only what is saved.');
    await user.click(button('Download'));
    expect((await downloaded()).text).toContain('Whole milk');
    await settle();
    expect(shownIn('Milk', 'Description')).toBe('New');
  });

  it('W06.5: too many products and a lost answer are said in the dialog, which stays', async () => {
    const many = Array.from({ length: 2001 }, (_, index) => ({ ...completeProducts()[1], id: 1000 + index, name: `Of many ${index}` }));
    const { user, server } = await renderBulk({ arrange: ({ products }) => products.push(...many) });
    await user.click(button('Export CSV'));
    await dialog();
    await user.click(button('Download'));
    await settle();
    expect(await dialog()).toHaveTextContent('The filter finds more than 2000 products, too many for one file. Please narrow it down.');
    expect(document.activeElement).toHaveTextContent('too many for one file');
    server.on('GET', EXPORT_PATH, () => Response.error());
    await user.click(button('Download'));
    await settle();
    expect(await dialog()).toHaveTextContent('The file could not be fetched. Please try again.');
    expect(downloadBlob).not.toHaveBeenCalled();
  });

  it('W06.5: the columns of the file are those of the contract, and the table has a label for each', () => {
    const { description } = (JSON.parse(readFileSync(CONTRACT, 'utf8')) as { paths: Record<string, { get: { description: string } }> })
      .paths[EXPORT_PATH]!.get;
    const [, listed = ''] = /the same in every language: ([^.]+)\./.exec(description) ?? [];
    expect(FILE_COLUMNS.map(([name]) => name)).toEqual(listed.split(',').map((name) => name.trim()));
    const all = COLUMN_SETS.find(({ key }) => key === 'all')?.columns ?? [];
    expect(new Set(['id', 'name', ...all.map(headerOf)])).toEqual(new Set(FILE_COLUMNS.map(([name]) => name)));
  });
});

describe('the CSV file of products: import (W06.5)', () => {
  it('W06.5: the preview says per row what would happen; "Import" does it and the table follows', async () => {
    const { user, stored, imports, start, allColumns, state } = await renderBulk();
    await checkFile(user, [
      ['id', 'name', 'description', 'kind', 'tareWeight', 'minStockAmount', 'freezable', 'stockUnit', 'parentProduct', 'keys', 'saturatedFat'],
      ['1', 'Milk', '', 'FOOD', '12.5', '1500', 'false', 'ml', 'Rye', 'Basic supply|Organic', '9'],
      ['', 'Salt', '', '', '', '', '', '', '', '', ''].map((text, index) => (index === 3 ? 'FOOD' : index === 6 ? 'true' : index === 7 ? 'g' : text)),
      ['', 'Rye', '', 'DISH', '', '2000', '', 'g', '', '', ''],
    ]);
    expect(imports()).toEqual([true]);
    expect(said()).toContain('Nothing has been imported yet. This is what the import would do:');
    expect(said()).toContain('New: 1, changed: 1, unchanged: 1, refused: 0');
    expect(document.getElementById('bulk-import-result')).toHaveFocus();
    const [milk, rye] = importRows();
    expect(milk).toBe('Milk (row 2): ChangedDescription: emptied, before “Whole milk”Parent product: now “Rye”, empty before'
      + 'Can be frozen: from “Yes” to “No”Minimum stock: from “1,000” to “1,500”Tare (g): now “12.5”, empty before'
      + 'Tags: from “Organic” to “Organic, Basic supply”of which saturates (g): from “2.3” to “9”'
      + 'Please check, this refuses nothing: There is more saturated fat than fat.');
    expect(rye).toMatch(/^Rye \(row 4\): NewFields with a value: \d+Name: RyeKind: Cooked dish.*Minimum stock: 2,000Type of the due date: Best before/);
    expect(importRows()).toHaveLength(2);
    await user.selectOptions(screen.getByLabelText('Show rows'), 'Unchanged (1)');
    expect(importRows()).toEqual(['Salt (row 3): Unchanged']);
    expect(stored('Milk').tareWeight).toBeUndefined();

    await start();
    expect(imports()).toEqual([true, true, false]);
    expect(said()).toContain('The file was imported. The table shows the new values.');
    expect(document.getElementById('bulk-import-result')).toHaveFocus();
    expect(screen.queryByRole('button', { name: 'Import' })).toBeNull();
    expect(stored('Milk')).toMatchObject({ tareWeight: 12.5, freezable: false, minStockAmount: 1500, parentProductId: stored('Rye').id });
    await user.click(await closeAtTheEnd(/^Close/));
    await expectFocusOnPage();
    expect(button('Import CSV')).toHaveFocus();
    await pageHas(() => screen.queryByRole('rowheader', { name: 'Rye' }) ?? undefined);
    await allColumns();
    expect([shownIn('Milk', 'Tare (g)'), shownIn('Milk', 'Parent product')]).toEqual(['12.5', 'Rye']);
    expect(state.products).toHaveLength(7);
  });

  it('W06.5: a refused row is named with its cell, its column and the reason, and nothing can be imported', async () => {
    const { user, stored, imports, state } = await renderBulk();
    await checkFile(user, [['name', 'tareWeight', 'productGroup', 'active'], ['Milk', '3', 'Fruit', 'true'],
      ['Flour', '1;5', 'Vegetable', 'maybe'], ['', '1', '', '']].map((cells) => cells.map((text) => text.replace(';', '-'))));
    expect(said()).toContain('Nothing can be imported as long as a row is refused. Refused rows: 2.');
    expect(said()).toContain('New: 0, changed: 1, unchanged: 0, refused: 2');
    expect(importRows()).toHaveLength(2);
    expect(importRows()[0]).toContain('Flour (row 3): RefusedActive (column active): ');
    expect(importRows()[0]).toContain('Tare (g) (column tareWeight): This is not a number. Write it with "." as decimal mark');
    expect(importRows()[0]).toContain('Product group (column productGroup): There is no entry with this name.');
    expect(importRows()[1]).toMatch(/^Without a name \(row 4\): RefusedName \(column name\): /);
    expect(button('Import')).toBeDisabled();
    // all rows: what is refused comes first
    await user.selectOptions(screen.getByLabelText('Show rows'), 'All (3)');
    expect(importRows().map((row) => row.split(' (')[0])).toEqual(['Flour', 'Without a name', 'Milk']);
    // another file starts anew
    await chooseFile(user, [HEAD, ['Milk', '3']]);
    expect(screen.queryByRole('list', { name: 'Rows of the file' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Import' })).toBeNull();
    expect([stored('Milk').tareWeight, state.products.length, imports()]).toEqual([undefined, 6, [true]]);
  });

  it.each([
    { file: '', message: 'The file is empty.' },
    { file: 'name,tare\nMilk,1', message: 'The name of column 2 is unknown.' },
    { file: 'name,name\nMilk,1', message: 'Column 2 occurs twice.' },
    { file: 'active\ntrue', message: 'The file needs the column id or name.' },
    { file: 'name\nMilk,1', message: 'Row 2 has more cells than there are columns.' },
    { file: 'name\n"Milk', message: 'The file cannot be read. Expected is a CSV file in UTF-8.' },
    { file: `name\n${'x\n'.repeat(2001)}`, message: 'The file has more than 2000 rows.' },
  ])('W06.5: a file that cannot be read as a whole is refused at its field: $message', async ({ file, message }) => {
    const { user } = await renderBulk();
    await checkFile(user, file);
    expect(said()).toBe('Nothing was imported.');
    expect(screen.getByText(message)).toBeVisible();
    expect(document.getElementById('bulk-import-file')).toHaveAttribute('aria-invalid', 'true');
    expect(document.body).not.toHaveFocus();
    expect(screen.queryByRole('button', { name: 'Import' })).toBeNull();
  });

  it('W06.5: without a file, or with one that is too large or gone, nothing is sent', async () => {
    const { user, imports } = await renderBulk();
    await enableUploads();
    await user.click(button('Import CSV'));
    await dialog();
    await user.click(button('Check file'));
    expect(screen.getByText('Please choose a file.')).toBeVisible();
    expect(document.getElementById('bulk-import-file')).toHaveFocus();
    await chooseFile(user, 'x'.repeat(10 * 1024 * 1024 + 1));
    await user.click(button('Check file'));
    expect(screen.getByText('The file is larger than 10 MiB.')).toBeVisible();
    expect(document.getElementById('bulk-import-file')).toHaveFocus();
    await chooseFile(user, [HEAD, ['Milk', '3']]);
    const input = document.getElementById('bulk-import-file') as HTMLInputElement;
    vi.spyOn(input.files?.[0] as File, 'arrayBuffer').mockRejectedValue(new DOMException('gone', 'NotReadableError'));
    await user.click(button('Check file'));
    await settle();
    expect(screen.getByText(/^The file could not be read\. It may have been changed/)).toBeVisible();
    expect(imports()).toEqual([]);
    await expectFocusOnPage();
  });

  it('W06.5: the bytes read for the check are the ones sent, never the file on the disk, which may change', async () => {
    const { user, stored, start } = await renderBulk();
    await enableUploads();
    await user.click(button('Import CSV'));
    await dialog();
    await chooseFile(user, [HEAD, ['Milk', '3']]);
    const chosen = (document.getElementById('bulk-import-file') as HTMLInputElement).files?.[0] as File;
    const read = vi.spyOn(chosen, 'arrayBuffer').mockResolvedValue(new TextEncoder().encode('name,tareWeight\nMilk,4').buffer);
    await user.click(button('Check file'));
    await vi.waitFor(() => expect(said()).not.toBe(''));
    await start();
    expect([stored('Milk').tareWeight, read.mock.calls.length]).toEqual([4, 1]);
  });

  it('W06.5: a corrected file is chosen again under the same name: the field is empty after every check', async () => {
    const { user, stored, start } = await renderBulk();
    await checkFile(user, [HEAD, ['Milk', 'x']]);
    const field = document.getElementById('bulk-import-file') as HTMLInputElement;
    expect([field.value, field.files?.length]).toEqual(['', 0]); // else Chromium says nothing of the same file
    expect(await dialog()).toHaveTextContent('Chosen file: products.csv. After correcting it, choose it here again.');
    await chooseFile(user, [HEAD, ['Milk', '4']]);
    expect(await dialog()).not.toHaveTextContent('Chosen file:');
    await user.click(button('Check file'));
    await vi.waitFor(() => expect(said()).toContain('changed: 1'));
    await start();
    expect(stored('Milk').tareWeight).toBe(4);
  });

  it('W06.5: "Check again" reads the file anew; one the browser refuses since it changed is chosen again', async () => {
    const { user, imports } = await renderBulk();
    await enableUploads();
    await user.click(button('Import CSV'));
    await dialog();
    await chooseFile(user, [HEAD, ['Milk', 'x']]);
    const field = document.getElementById('bulk-import-file') as HTMLInputElement;
    const read = vi.spyOn(field.files?.[0] as File, 'arrayBuffer');
    await user.click(button('Check file'));
    await vi.waitFor(() => expect(said()).toContain('Refused rows: 1'));
    read.mockResolvedValue(new TextEncoder().encode('name,tareWeight\nMilk,4').buffer);
    await user.click(button('Check again'));
    await vi.waitFor(() => expect(said()).toContain('changed: 1'));
    read.mockRejectedValue(new DOMException('changed', 'NotReadableError'));
    await user.click(button('Check again'));
    await settle();
    expect(screen.getByText(/^The file could not be read\. It may have been changed/)).toBeVisible();
    expect(field.value).toBe('');
    expect(screen.queryByRole('button', { name: 'Import' })).toBeNull();
    await chooseFile(user, [HEAD, ['Milk', '5']]);
    await user.click(button('Check file'));
    await vi.waitFor(() => expect(importRows()).toEqual(['Milk (row 2): ChangedTare (g): now “5”, empty before']));
    expect(imports()).toEqual([true, true, true]);
  });

  it('W06.5, W00.7: a running check is cancelled by the button and by Escape, and leaves no trace', async () => {
    const { user, server } = await renderBulk();
    await enableUploads();
    const held = holdAnswers('POST', IMPORT_PATH);
    held.before(server);
    for (const cancel of [async () => user.click(button('Cancel')), async () => user.keyboard('{Escape}')]) {
      await user.click(button('Import CSV'));
      await dialog();
      await chooseFile(user, [HEAD, ['Milk', '3']]);
      const { length } = server.requestsTo('POST', IMPORT_PATH);
      await user.click(button('Check file'));
      await vi.waitFor(() => expect(server.requestsTo('POST', IMPORT_PATH)).toHaveLength(length + 1));
      await cancel();
      await pageHas(() => document.querySelector('[role="dialog"]') === null || undefined);
      expect(server.requestsTo('POST', IMPORT_PATH).at(-1)?.signal.aborted).toBe(true);
    }
    held.open();
    await settle();
    expect(document.querySelector('[role="dialog"], [role="alert"]')).toBeNull();
    await expectFocusOnPage();
  });

  it('W06.5: a row that names its product by its number only is called by its name, and shows no change it does not make', async () => {
    const { user } = await renderBulk();
    await checkFile(user, [['id', 'name', 'tareWeight'], ['1', '', '3'], ['99', '', '3']]);
    expect(importRows()[0]).toMatch(/^Milk \(row 2\): RefusedName \(column name\): .*Tare \(g\): now “3”, empty before$/);
    expect(importRows()[0]).not.toContain('emptied');
    expect(importRows()[1]).toMatch(/^Without a name \(row 3\): Refused/);
  });

  it('FM-U-6, W06.5, D68: a row with another stock unit says what it does; what stands against it is refused at its cells', async () => {
    const { user, stored, start } = await renderBulk({ arrange: ({ products }) => {
      Object.assign(products[1]!, { minStockAmount: 1500 });
    } });
    await checkFile(user, [['name', 'stockUnit'], ['Milk', 'Piece'], ['Flour', 'Kilogram']]);
    expect(importRows()[0]).toMatch(/^Milk \(row 2\): Refused.*Stock unit \(column stockUnit\): "Milk" has stock or bookings in Millilitre/);
    expect(importRows()[0]).toMatch(/Minimum stock \(column minStockAmount\): There is no conversion from Millilitre to Piece/);
    expect(importRows()[0]).not.toContain('What it still has in stock');
    await chooseFile(user, [['name', 'stockUnit'], ['Flour', 'Kilogram']]);
    await user.click(button('Check file'));
    await vi.waitFor(() => expect(importRows()).toEqual([expect.stringContaining('Minimum stock: from “1,500” to “1.5”')]));
    expect(importRows()[0]).toContain('What it still has in stock is converted into the new stock unit; past bookings keep their unit.');
    await start();
    expect(stored('Flour')).toMatchObject({ stockUnitId: 2, minStockAmount: 1.5 });
  });

  it('FM-U-3, W06.5, D68: another purchase unit of a product recorded in packages is refused at its cell', async () => {
    const { user } = await renderBulk({ arrange: ({ recordedPackages }) => {
      recordedPackages.push({ barcodeId: 11, unitId: 4 });
    } });
    await checkFile(user, [['name', 'purchaseUnit'], ['Milk', 'Piece']]);
    expect(importRows()[0]).toMatch(
      /^Milk \(row 2\): Refused.*Purchase unit \(column purchaseUnit\): Stock, bookings or prices of "Milk" are recorded in Package/);
  });

  it('FM-U-6, W06.5: a new product has no stock to convert, so its row says nothing about it', async () => {
    const { user } = await renderBulk();
    await checkFile(user, [['name', 'stockUnit'], ['Barley', 'Gram']]);
    expect(importRows()[0]).toMatch(/^Barley \(row 2\): .*Stock unit/);
    expect(importRows()[0]).not.toContain('still has in stock');
  });

  it('W06.5, W06.4: with an entry someone else ruled out no file is taken', async () => {
    const { user, state, allColumns } = await renderBulk();
    await allColumns();
    await user.click(gridCell('Flour', 'Minimum stock'));
    await user.keyboard('3{Enter}');
    Object.assign(state.products[1]!, { version: 4, stockTracked: false });
    await user.click(button('Save'));
    await settle();
    expect(screen.getByText('Changed cells: 0, products: 0')).toBeVisible();
    await user.click(button('Import CSV'));
    expect(await dialog()).toHaveTextContent('The table still has open changes.');
  });

  it('W06.5: the same change to another product is another preview', async () => {
    const { user, stored, state, imports, start } = await renderBulk();
    await checkFile(user, [HEAD, ['Milk', '3']]);
    Object.assign(stored('Milk'), { name: 'Old milk', version: 1 });
    state.products.push({ ...completeProducts()[0], id: 77, name: 'Milk', tareWeight: undefined });
    await start();
    expect([imports(), stored('Milk').tareWeight]).toEqual([[true, true], undefined]);
    expect(said()).toContain('products have been changed since the preview');
  });

  it('W06.5: after an import the table shows all products again, not only those that were changed', async () => {
    const { user, start } = await renderBulk();
    await user.click(gridCell('Milk', 'Description'));
    await user.keyboard('New{Enter}');
    await user.click(button('Show changed only'));
    await user.click(button('Save'));
    await settle();
    expect(screen.queryByRole('rowheader', { name: 'Flour' })).toBeNull();
    await checkFile(user, [HEAD, ['Milk', '3']]);
    await start();
    await user.click(await closeAtTheEnd(/^Close/));
    expect(await pageHas(() => screen.queryByRole('rowheader', { name: 'Flour' }) ?? undefined)).toBeVisible();
  });

  it('W06.5: after a lost answer a file whose rows are refused now is not called imported', async () => {
    const { user, server, start, stored } = await renderBulk();
    await checkFile(user, [['id', 'tareWeight'], [String(4), '3']]);
    const answer = server.handlerFor('POST', IMPORT_PATH);
    server.on('POST', IMPORT_PATH, (request) => {
      if (new URL(request.url).searchParams.get('dryRun') === 'true') {
        return answer(request);
      }
      stored('Gouda').id = 404; // deleted
      return new Response('', { status: 502 });
    });
    await start();
    expect(said()).toContain('so it is not certain whether the file was imported.');
    expect(said()).toContain('refused: 1');
  });

  it('W06.5: with open changes no file is taken: they stay, and the dialog says what to do', async () => {
    const { user, imports } = await renderBulk();
    await user.click(gridCell('Milk', 'Description'));
    await user.keyboard('New'); // still in the editor
    await user.click(button('Import CSV'));
    expect(await dialog()).toHaveTextContent('The table still has open changes. Please save or discard them first');
    expect(document.getElementById('bulk-import-file')).toBeNull();
    await user.click(await closeAtTheEnd(/^Close/));
    await expectFocusOnPage();
    expect([shownIn('Milk', 'Description'), imports()]).toEqual(['New', []]);
  });

  it('W06.5, W06.4: what someone else saved after the preview is shown before it is overwritten', async () => {
    const { user, stored, imports, start } = await renderBulk();
    await checkFile(user, [HEAD, ['Milk', '3']]);
    Object.assign(stored('Milk'), { version: 5, tareWeight: 30 });
    await start();
    expect(imports()).toEqual([true, true]);
    expect(said()).toContain('Nothing has been imported yet: products have been changed since the preview');
    expect(importRows()).toEqual(['Milk (row 2): ChangedTare (g): from “30” to “3”']);
    expect(stored('Milk').tareWeight).toBe(30);
    await start();
    expect(stored('Milk').tareWeight).toBe(3);
  });

  it('W06.5: a change in the very moment of the import is shown afterwards', async () => {
    const { user, stored, server, start } = await renderBulk();
    await checkFile(user, [HEAD, ['Flour', '4'], ['Milk', '3']]);
    const answer = server.handlerFor('POST', IMPORT_PATH);
    server.on('POST', IMPORT_PATH, (request) => {
      if (new URL(request.url).searchParams.get('dryRun') !== 'true') {
        Object.assign(stored('Milk'), { version: 5, tareWeight: 30 });
      }
      return answer(request);
    });
    await start();
    expect(said()).toContain('Rows that were imported differently from the preview: 1');
    expect(importRows()).toEqual(['Milk (row 3): ChangedThis was imported differently from what the preview showed.Tare (g): from “30” to “3”']);
  });

  it('W06.5: refused in the very moment of the import: nothing was imported, the cells are named', async () => {
    const { user, stored, server, start } = await renderBulk();
    await checkFile(user, [HEAD, ['Flour', '4'], ['Milk', '3']]);
    const answer = server.handlerFor('POST', IMPORT_PATH);
    server.on('POST', IMPORT_PATH, (request) => (new URL(request.url).searchParams.get('dryRun') === 'true' ? answer(request)
      : problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed', { errors: [{ field: 'rows[1].name', code: 'CONCURRENT_MODIFICATION',
        message: 'Someone else has changed this entry in the meantime.' }] })));
    await start();
    expect(said()).toContain('Nothing was imported, although the preview found no error');
    expect(said()).toContain('changed: 1, unchanged: 0, refused: 1');
    expect(importRows()[0]).toContain('Milk (row 3): RefusedName (column name): Someone else has changed this entry in the meantime.');
    expect([button('Import').hasAttribute('disabled'), stored('Flour').tareWeight]).toEqual([true, undefined]);
    server.on('POST', IMPORT_PATH, answer);
    await user.click(button('Check again'));
    await settle();
    await start();
    expect(stored('Milk').tareWeight).toBe(3);
  });

  it('W06.5: a refusal that names no row says that nothing was imported, and why', async () => {
    const { user, server, start } = await renderBulk();
    await checkFile(user, [HEAD, ['Milk', '3']]);
    const answer = server.handlerFor('POST', IMPORT_PATH);
    server.on('POST', IMPORT_PATH, (request) => (new URL(request.url).searchParams.get('dryRun') === 'true' ? answer(request)
      : problemResponse(409, 'CONCURRENT_MODIFICATION', 'Someone else was faster.')));
    await start();
    expect(said()).toBe('Nothing was imported. Someone else was faster.');
    await expectFocusOnPage();
  });

  it.each([
    { saved: true, checked: true, says: 'The answer of the server did not arrive, but all products now have the values of the file.' },
    { saved: false, checked: true, says: 'so it is not certain whether the file was imported. This is what the file would still do now:' },
    { saved: true, checked: false, says: 'so it is not known whether the file was imported.' },
  ])('W06.5, W00.7: a lost answer: the table is read again and the page says what is known (saved: $saved, server back: $checked)', async ({ saved, checked, says }) => {
    const { user, server, start, stored, allColumns } = await renderBulk();
    await allColumns();
    await checkFile(user, [HEAD, ['Milk', '3']]);
    const answer = server.handlerFor('POST', IMPORT_PATH);
    let isLost = false;
    server.on('POST', IMPORT_PATH, async (request) => {
      if (new URL(request.url).searchParams.get('dryRun') !== 'true') {
        isLost = true;
        if (saved) {
          await answer(request);
        }
        return new Response('', { status: 502 });
      }
      return isLost && !checked ? Response.error() : answer(request);
    });
    const reads = server.requestsTo('GET', PRODUCTS_PATH).length;
    await start();
    expect(said()).toContain(says);
    expect(server.requestsTo('GET', PRODUCTS_PATH).length).toBeGreaterThan(reads);
    expect(stored('Milk').tareWeight).toBe(saved ? 3 : undefined);
    expect(shownIn('Milk', 'Tare (g)')).toBe(saved ? '3' : '');
    await expectFocusOnPage();
  });

  it('W06.5, W00.7: while the import runs the dialog stays, and leaving waits for the answer', async () => {
    const { user, server, router, stored } = await renderBulk();
    await checkFile(user, [HEAD, ['Milk', '3']]);
    const answer = server.handlerFor('POST', IMPORT_PATH);
    const held = holdAnswers('POST', IMPORT_PATH);
    held.before(server);
    const wait = server.handlerFor('POST', IMPORT_PATH);
    server.on('POST', IMPORT_PATH, (request) => (new URL(request.url).searchParams.get('dryRun') === 'true' ? answer(request) : wait(request)));
    await user.click(button('Import'));
    await vi.waitFor(() => expect(server.requestsTo('POST', IMPORT_PATH)).toHaveLength(3));
    await user.keyboard('{Escape}');
    expect(await dialog()).toBeVisible();
    const left = router.push('/products');
    await settle();
    expect(router.currentRoute.value.path).toBe('/products/bulk');
    held.open();
    await left;
    expect([router.currentRoute.value.path, stored('Milk').tareWeight]).toEqual(['/products', 3]);
    expect(await pageHas(() => screen.queryByText('The CSV file of products was imported.') ?? undefined)).toBeVisible();
  });

  it.each([
    { ends: 'imported', says: 'The CSV file of products was imported.', stores: 3, role: 'status' },
    { ends: 'different', says: 'The CSV file of products was not imported. Please check the file again to see why.', stores: 30, role: 'alert' },
    { ends: 'refused', says: 'The CSV file of products was not imported. Please check the file again to see why.', stores: undefined, role: 'alert' },
    { ends: 'lost', says: 'it is not known whether the CSV file of products was imported', stores: undefined, role: 'alert' },
    { ends: 'lost, refused now', says: 'it is not known whether the CSV file of products was imported', stores: undefined, role: 'alert' },
    { ends: 'lost, but imported', says: 'The CSV file of products was imported.', stores: 3, role: 'status' },
    { ends: 'raced', says: 'Rows that were imported differently from the preview: 1', stores: 3, role: 'alert' },
  ])('W06.5, W00.7: leaving waits from the press of "Import" on, also during the second check; the next page says how it ended ($ends)', async ({ ends, says, stores, role }) => {
    const { user, server, router, stored } = await renderBulk();
    const milk = stored('Milk');
    await checkFile(user, [['id', 'tareWeight'], [String(milk.id), '3']]);
    const answer = server.handlerFor('POST', IMPORT_PATH);
    server.on('POST', IMPORT_PATH, (request) => {
      if (new URL(request.url).searchParams.get('dryRun') !== 'true') {
        if (ends === 'refused') {
          return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed');
        }
        if (ends === 'lost, but imported') {
          return Promise.resolve(answer(request)).then(() => new Response('', { status: 502 }));
        }
        if (ends.startsWith('lost')) {
          milk.id = ends === 'lost' ? milk.id : 404; // deleted
          return new Response('', { status: 502 });
        }
        if (ends === 'raced') {
          stored('Milk').tareWeight = 30;
        }
      }
      return answer(request);
    });
    const held = holdAnswers('POST', IMPORT_PATH, (request) => new URL(request.url).searchParams.get('dryRun') === 'true');
    held.before(server);
    if (ends === 'different') {
      Object.assign(stored('Milk'), { tareWeight: 30, version: 5 });
    }
    await user.click(button('Import'));
    await vi.waitFor(() => expect(server.requestsTo('POST', IMPORT_PATH)).toHaveLength(2));
    const left = router.push('/products');
    await settle();
    expect(router.currentRoute.value.path).toBe('/products/bulk');
    held.open();
    await left;
    expect(router.currentRoute.value.path).toBe('/products');
    const said = await pageHas(() => screen.queryByText(says, { exact: false }) ?? undefined);
    expect(said).toBeVisible();
    expect(said.closest('[role="alert"], [role="status"]')).toHaveAttribute('role', role);
    expect(milk.tareWeight).toBe(stores);
  });

  const nextPage = () => within(screen.getByRole('dialog')).getByRole('button', { name: 'Next page' });

  it('W06.5: a file of 2,000 products is shown in parts, the refused rows first; the pages take the keyboard', async () => {
    const { user } = await renderBulk();
    const rows = Array.from({ length: 2000 }, (_, index) => [`Product ${index}`, index % 20 === 19 ? 'x' : String(index)]);
    await checkFile(user, [[...HEAD, 'stockUnit'], ...rows.map((cells) => [...cells, 'g'])]);
    expect(said()).toContain('New: 1,900, changed: 0, unchanged: 0, refused: 100');
    expect(importRows()).toHaveLength(50);
    expect(screen.getByText('Rows 1 to 50 of 100')).toHaveAttribute('role', 'status');
    await user.click(nextPage());
    expect(screen.getByText('Rows 51 to 100 of 100')).toBeVisible();
    expect(nextPage()).toBeDisabled();
    await expectFocusOnPage();
    await user.selectOptions(screen.getByLabelText('Show rows'), 'All (2,000)');
    expect(importRows()[0]).toContain('Product 19 (row 21): Refused');
    expect(importRows()).toHaveLength(50);
  }, 60_000);

  it('W06.5, Q-I18N-3: the files of both languages are read back; the preview speaks German', async () => {
    const { user, stored, allColumns } = await renderBulk({ german: true, arrange: ({ products }) => {
      Object.assign(products[0]!, { tareWeight: 1.5, name: 'Milk' });
      products.push(completeProducts()[0]);
    } });
    await user.click(button('CSV exportieren'));
    await dialog();
    await user.click(button('Herunterladen'));
    const { name, text } = await downloaded();
    expect(name).toMatch(/^Lebensmittel-/);
    expect(text).toContain('id;name;');
    expect(text).toContain(';1,5;');
    await settle();
    await checkFile(user, text, true);
    expect(said()).toBe('Die Datei ändert nichts: Alle Lebensmittel haben diese Werte bereits.Neu: 0, geändert: 0, unverändert: 7, abgelehnt: 0');
    expect(button('Importieren')).toBeDisabled();
    await chooseFile(user, text.replace(';1,5;', ';2,75;'));
    await user.click(button('Datei prüfen'));
    await vi.waitFor(() => expect(said()).toContain('geändert: 1'));
    expect(importRows('Zeilen der Datei')).toEqual(['Milk (Zeile 6): GeändertTara (g): von „1,5“ auf „2,75“']);
    await user.click(button('Importieren'));
    await settle();
    expect(stored('Milk').tareWeight).toBe(2.75);
    // and one written in English
    await user.click(await closeAtTheEnd(/schließen$/));
    await checkFile(user, [HEAD, ['Milk', '3.25']], true);
    expect(importRows('Zeilen der Datei')).toEqual(['Milk (Zeile 2): GeändertTara (g): von „2,75“ auf „3,25“']);
    await user.click(within(await dialog()).getByRole('button', { name: 'Abbrechen' }));
    await allColumns();
    expect(shownIn('Milk', 'Tara (g)')).toBe('2,75');
  });

  it('W06.5, FM-P-2: a parent of the same name that is another product, and tags with a separator, are told apart', async () => {
    const { user } = await renderBulk({ arrange: (state) => {
      state.keys.keys.find(({ id }) => id === 81)!.name = 'a|b';
    } });
    await checkFile(user, [['id', 'name', 'parentProduct', 'stockUnit', 'keys'], ['3', 'Hard cheese', '', 'g', ''],
      ['', 'Cheese', '', 'g', ''], ['4', 'Gouda', 'Cheese', 'g', 'a\\|b|Basic supply']]);
    expect(importRows().at(-1)).toBe('Gouda (row 4): ChangedParent product: another product called “Cheese”'
      + 'Tags: now “a|b, Basic supply”, empty before');
  });
});
