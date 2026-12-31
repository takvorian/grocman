import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { settle } from '@/test/app';
import { onPage, pageBecomes } from '@/test/events';
import { jsonResponse, problemResponse } from '@/test/fakeServer';
import {
  button, copiesOf, fakeTab, listRows, placeNames, READER, renderPrint, scan, search, searchField,
} from '@/test/labels/labelPages';
import { ENTRIES_PATH, PRINT_LIST_PATH, SCAN_PATH } from '@/test/labels/labelsServer';
import { problem } from '@/test/masterData/masterDataServer';
import { chooseAction, holdAnswers, lastQuery, plain, replace, sent } from '@/test/pageActions';
import { reportRejectionsToWindow } from '@/test/rejections';
import { PRODUCTS_PATH } from '@/test/products/productsServer';

const LISTED = { 1: 2, 3: 1 };
const list = () => within(screen.getByRole('region', { name: /^Print list · products/ }));
/** The codes that were not added, with their reasons. */
const failures = () => screen.getAllByRole('listitem').map(({ textContent }) => plain(textContent))
  .filter((text) => /^(?:Further codes|[^ ]+: )/.test(text));
const heading = () => plain(screen.getByRole('heading', { name: /^Print list/ }).textContent);
const editText = async (user: Awaited<ReturnType<typeof renderPrint>>['user'], name: string, text: string) => {
  await user.click(button(`Change the label text of ${name}`));
  const field = await onPage(() => screen.queryByRole('textbox', { name: `Label text of ${name}` }));
  await replace(user, field, text);
  return field;
};

describe('the print list (W27.1)', () => {
  it('W27.1: the products with label text and number of labels, and the sums', async () => {
    await renderPrint({ listed: LISTED });
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Print QR labels');
    expect(listRows().map((row) => row.slice(0, 2))).toEqual([['Milk', 'Milk 3.5'], ['Cheese', 'Cheese (name)']]);
    expect(copiesOf('Milk')).toHaveValue('2');
    expect(heading()).toBe('Print list · products: 2 · labels: 3');
  });

  it('W27.1, W00.3: the page in German', async () => {
    await renderPrint({ listed: LISTED, german: true });
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('QR-Etiketten drucken');
    expect(screen.getByRole('heading', { name: 'Druckliste · Lebensmittel: 2 · Etiketten: 3' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Etikett 1, Zeile 1, Spalte 1: Milk, gedruckt: Milk 3.5' })).toBeInTheDocument();
  });

  it('W27.1: a product is found by its name and added; again adds a label', async () => {
    const { user, server } = await renderPrint();
    await search(user, 'our');
    const results = within(await screen.findByRole('group', { name: 'Products found for “our”' }));
    await user.click(results.getByRole('button', { name: 'Add Flour' }));
    await screen.findByText('Added: Flour. Labels: 1.');
    expect(await sent(server.requestsTo('POST', ENTRIES_PATH)[0])).toEqual({ items: [{ productId: 2, copies: 1 }] });
    await user.click(results.getByRole('button', { name: 'Add Flour' }));
    await screen.findByText('Added: Flour. Labels: 2.');
    expect(results.getByText('on the list, labels: 2')).toBeInTheDocument();
    await vi.waitFor(() => expect(listRows()).toHaveLength(1));
    await user.click(results.getByRole('button', { name: 'Close results' }));
    expect(searchField()).toHaveFocus();
  });

  it('W27.1: many products found are said; none too, and an empty search does nothing', async () => {
    const { user, server } = await renderPrint({ arrange: ({ products }) => {
      const [milk] = products.products;
      products.products.push(...Array.from({ length: 25 }, (_none, index) => ({ ...milk!, id: 200 + index,
        name: `Jam ${index}` })));
    } });
    await search(user, 'jam');
    expect(await screen.findByText('The first 20 of 25 products. Type more of the name to find fewer.')).toBeInTheDocument();
    await search(user, 'nothing');
    expect(await screen.findByText('No product and no code found for “nothing”.')).toBeInTheDocument();
    const before = server.requests.length;
    await search(user, '  ');
    await settle();
    expect(server.requests).toHaveLength(before);
  });

  it('W27.1, FM-QR-2: a barcode or the code of a label, typed, adds its product at once', async () => {
    const { user } = await renderPrint();
    await search(user, '4001234567893');
    await screen.findByText('Added: Milk. Labels: 1.');
    await vi.waitFor(() => expect(searchField()).toHaveValue(''));
    await search(user, 'grocman:p:2');
    await screen.findByText('Added: Flour. Labels: 1.');
    await vi.waitFor(() => expect(listRows().map(([name]) => name)).toEqual(['Milk', 'Flour']));
  });

  it('W27.1, W04.4: a hand scanner works wherever the focus is, and gives the field back what it had', async () => {
    const { user } = await renderPrint({ listed: LISTED });
    await user.click(copiesOf('Cheese'));
    await scan(user, '4001234567893');
    await screen.findByText('Added: Milk. Labels: 3.');
    expect(copiesOf('Cheese')).toHaveValue('1');
    await vi.waitFor(() => expect(copiesOf('Milk')).toHaveValue('3'));
    button('Empty list').focus(); // its Enter must not press the button
    await scan(user, 'MILK-2');
    await screen.findByText('Added: Milk. Labels: 4.');
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it.each([
    ['grocman:p:99', 'grocman:p:99: This label is not known here.'],
    ['grocman:l:1', 'grocman:l:1: This label is not known here.'],
    ['GRCY:p:1', 'GRCY:p:1: This label is not known here.'],
  ])('W27.1, FM-QR-7: the unknown label %s is said', async (code, message) => {
    const { user } = await renderPrint();
    await search(user, code);
    await vi.waitFor(() => expect(failures()).toEqual([message]));
    expect(searchField()).toHaveValue(code);
    expect(listRows().flat()).toEqual(['There are no entries yet.']);
  });

  it('W27.1, FM-QR-8: a code that will stand for something else than a product is said, too', async () => {
    const { user, server } = await renderPrint();
    server.on('GET', SCAN_PATH, () => jsonResponse({})); // as the contract allows for later kinds of labels
    await scan(user, 'grocman:s:7');
    await vi.waitFor(() => expect(failures()).toEqual(['grocman:s:7: This label does not belong to a product.']));
  });

  it('W27.1: a text that can be no barcode is a name', async () => {
    const { user } = await renderPrint();
    await search(user, 'a/b;c');
    expect(await screen.findByText('No product and no code found for “a/b;c”.')).toBeInTheDocument();
  });

  it('W27.1: a scanned barcode nobody knows is said, and stays until it is closed', async () => {
    const { user } = await renderPrint();
    await scan(user, '4009999999991');
    await vi.waitFor(() => expect(failures()).toEqual([expect.stringMatching(/^4009999999991: /)]));
    const message = screen.getByText(/^4009999999991: /).closest('[role=status]') as HTMLElement; // polite
    await user.click(within(message).getByRole('button', { name: /close/i }));
    expect(failures()).toEqual([]);
  });

  it('W27.1: several scans that fail are all said, the newest first, and counted beyond five', async () => {
    const { user, state } = await renderPrint();
    const codes = ['40090001', '40090002', '40090003', '40090004', '40090005', '40090006', '40090007'];
    const shown = () => failures().map((text) => text.replace(/(\d{8}): .*/, '$1'));
    for (const [index, code] of codes.entries()) {
      await scan(user, code);
      await vi.waitFor(() => expect(shown()[0]).toBe(code));
      expect(shown()).toHaveLength(Math.min(index + 1, 6));
    }
    expect(shown()).toEqual([...codes.slice(2).reverse(), 'Further codes that were not added: 2']);
    await scan(user, '4001234567893'); // one that is known hides none of them
    await screen.findByText('Added: Milk. Labels: 1.');
    expect(shown()).toHaveLength(6);
    await scan(user, codes[4]!); // again: named once
    await vi.waitFor(() => expect(shown()[0]).toBe(codes[4]));
    expect(shown().filter((code) => code === codes[4])).toHaveLength(1);
    state.products.barcodes.push({ id: 90, version: 0, productId: 2, barcode: codes[4]! });
    await scan(user, codes[4]!); // known by now
    await screen.findByText('Added: Flour. Labels: 1.');
    expect(shown()).not.toContain(codes[4]);
  });

  it('W27.1, W04.4: an unknown code scanned again is said again: its line is drawn anew, so that it is read out', async () => {
    const { user } = await renderPrint();
    const line = () => screen.getAllByRole('listitem').find((item) => item.textContent.includes('40090001'));
    await scan(user, '40090001');
    await vi.waitFor(() => expect(line()).toBeDefined());
    const before = line();
    await scan(user, '40090001');
    await vi.waitFor(() => expect(line()).not.toBe(before));
    expect(failures()).toHaveLength(1);
  });

  it('W27.1, Q-UX-1: a scan that is added takes the message about its failure away: the focus on its button goes on, never to the body', async () => {
    const { user, server } = await renderPrint();
    const answer = server.handlerFor('GET', SCAN_PATH);
    server.on('GET', SCAN_PATH, () => problem(404, 'BARCODE_NOT_FOUND'));
    await scan(user, '4001234567893');
    await vi.waitFor(() => expect(failures()).toHaveLength(1));
    screen.getByRole('button', { name: 'Close message' }).focus();
    server.on('GET', SCAN_PATH, answer);
    await scan(user, '4001234567893');
    await screen.findByText('Added: Milk. Labels: 1.');
    await settle();
    expect(failures()).toHaveLength(0);
    expect(document.body).not.toHaveFocus();
  });

  it('W27.1: a typed code that fails is replaced by the next typed one, a scanned one stays', async () => {
    const { user } = await renderPrint();
    await scan(user, 'grocman:p:98');
    await vi.waitFor(() => expect(failures()).toHaveLength(1));
    await search(user, 'grocman:p:99');
    await vi.waitFor(() => expect(failures()).toHaveLength(2));
    await search(user, 'grocman:p:97');
    await vi.waitFor(() => expect(failures().map((text) => text.split(': ')[0])).toEqual(['grocman:p:97', 'grocman:p:98']));
  });

  it('W27.1, W00.7: a scan whose answer is lost is named, too', async () => {
    reportRejectionsToWindow();
    const { user, server } = await renderPrint();
    server.on('POST', ENTRIES_PATH, () => problem(500, 'INTERNAL_ERROR'));
    await scan(user, '4001234567893');
    await vi.waitFor(() => expect(failures())
      .toEqual(['4001234567893: The server did not answer. Please check on the list whether it was added.']));
  });

  it.each([
    ['button', 'Create PDF'], ['button', 'Test print (frames only)'], ['button', 'Add by …'],
    ['button', 'Change the label text of Cheese'], ['link', 'Manage formats'], ['textbox', 'Number of labels for Cheese'],
  ])('W27.1, W04.4: a scanned code with a space on the %s "%s" is looked up whole and presses nothing', async (role, name) => {
    const { open } = fakeTab();
    const { user, server, state, router } = await renderPrint({ listed: LISTED });
    state.products.barcodes.push({ id: 90, version: 0, productId: 2, barcode: 'ABC 12345' });
    const target = screen.getByRole(role, { name });
    target.focus();
    await scan(user, 'ABC 12345');
    await screen.findByText('Added: Flour. Labels: 1.');
    await settle();
    expect(lastQuery(server, SCAN_PATH)).toEqual({ code: 'ABC 12345' });
    expect(target).toHaveFocus();
    expect(open).not.toHaveBeenCalled();
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(copiesOf('Cheese')).toHaveValue('1');
    expect(router.currentRoute.value.name).toBe('labels');
  });

  it('W27.1, W04.4: the next scan may follow at once, also into a field', async () => {
    const { user } = await renderPrint({ listed: LISTED });
    await user.click(copiesOf('Cheese'));
    await scan(user, '4001234567893', 'grocman:p:2', 'MILK-2');
    await screen.findByText('Added: Milk. Labels: 4.');
    await vi.waitFor(() => expect(heading()).toBe('Print list · products: 3 · labels: 6'));
    expect(copiesOf('Cheese')).toHaveValue('1');
  });

  it('W27.1, FM-QR-4: more than 500 labels of a product are refused with its name', async () => {
    const { user } = await renderPrint({ listed: { 1: 500 } });
    await search(user, 'grocman:p:1');
    await vi.waitFor(() => expect(failures()).toEqual(['grocman:p:1: Milk: The value must be at most 500.']));
  });

  it('W27.1: the number is saved when the field is left or with Enter, Escape takes it back', async () => {
    const { user, server, state } = await renderPrint({ listed: LISTED });
    await replace(user, copiesOf('Milk'), '5');
    await user.tab();
    await vi.waitFor(() => expect(heading()).toBe('Print list · products: 2 · labels: 6'));
    expect(await sent(server.requestsTo('PUT', `${ENTRIES_PATH}/11`)[0])).toEqual({ copies: 5, version: 0 });
    await replace(user, copiesOf('Milk'), '6{Enter}');
    await vi.waitFor(() => expect(state.entries[0]).toMatchObject({ copies: 6, version: 2 }));
    await replace(user, copiesOf('Milk'), '9{Escape}');
    expect(copiesOf('Milk')).toHaveValue('6');
    await user.tab();
    await settle();
    expect(server.requestsTo('PUT', `${ENTRIES_PATH}/11`)).toHaveLength(2);
  });

  it('W27.1: Enter and then Tab save the number once', async () => {
    const hold = holdAnswers('PUT', `${ENTRIES_PATH}/11`);
    const { user, server } = await renderPrint({ listed: LISTED, before: hold.before });
    await replace(user, copiesOf('Milk'), '5{Enter}');
    await user.tab();
    hold.open();
    await vi.waitFor(() => expect(heading()).toBe('Print list · products: 2 · labels: 6'));
    await settle();
    expect(server.requestsTo('PUT', `${ENTRIES_PATH}/11`)).toHaveLength(1);
    expect(copiesOf('Milk')).toHaveValue('5');
  });

  it('W27.1: a number out of range stays at its field and is not sent', async () => {
    const { user, server } = await renderPrint({ listed: LISTED });
    await replace(user, copiesOf('Milk'), '501{Enter}');
    await vi.waitFor(() => expect(copiesOf('Milk')).toHaveAccessibleDescription(/500/));
    await replace(user, copiesOf('Milk'), '{Enter}');
    await vi.waitFor(() => expect(copiesOf('Milk')).toHaveAccessibleDescription('Please fill in this field.'));
    expect(server.requestsTo('PUT', `${ENTRIES_PATH}/11`)).toHaveLength(0);
  });

  it('W27.1: what the server refuses of a number is shown at its field', async () => {
    const { user, server } = await renderPrint({ listed: LISTED });
    server.on('PUT', `${ENTRIES_PATH}/11`, () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid.',
      { errors: [{ field: 'copies', code: 'MAX', message: 'At most 3.' }] }));
    await replace(user, copiesOf('Milk'), '4{Enter}');
    await vi.waitFor(() => expect(copiesOf('Milk')).toHaveAccessibleDescription('At most 3.'));
  });

  it('W27.1: an entry changed in another tab: the change is refused, the list shows the current state', async () => {
    const { user, state } = await renderPrint({ listed: LISTED });
    Object.assign(state.entries[0]!, { copies: 7, version: 1 });
    await replace(user, copiesOf('Milk'), '5{Enter}');
    expect(await screen.findByRole('alert')).toHaveTextContent(/^The entry “Milk” was not changed/);
    await vi.waitFor(() => expect(copiesOf('Milk')).toHaveValue('7'));
    await user.click(within(screen.getByRole('alert')).getByRole('button', { name: /close/i }));
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('W27.1: a product deleted meanwhile is gone from the list, and the page says so', async () => {
    const { user, state } = await renderPrint({ listed: LISTED });
    state.products.products.splice(0, 1);
    await replace(user, copiesOf('Milk'), '5{Enter}');
    expect(await screen.findByRole('alert')).toHaveTextContent(/^“Milk” is no longer on the print list/);
    await vi.waitFor(() => expect(listRows().map(([name]) => name)).toEqual(['Cheese']));
  });

  it('W27.1: an entry is removed with its version; removed elsewhere already is as good', async () => {
    const { user, server, state } = await renderPrint({ listed: LISTED });
    await chooseAction(user, list().getByRole('table'), 'Milk', 'Remove from the list');
    await vi.waitFor(() => expect(listRows()).toHaveLength(1));
    expect(server.requestsTo('DELETE', `${ENTRIES_PATH}/11`)[0]?.headers.get('If-Match')).toBe('"0"');
    state.entries = [];
    await chooseAction(user, list().getByRole('table'), 'Cheese', 'Remove from the list');
    await screen.findByText('There are no entries yet.');
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it.each([['Milk', LISTED], ['Milk', { 1: 2 }], ['Cheese', LISTED]])(
    'W27.1, Q-UX-1: after "%s" was removed, the focus is on the print list', async (name, listed) => {
      const { user } = await renderPrint({ listed });
      const rows = listRows().length;
      await chooseAction(user, list().getByRole('table'), name, 'Remove from the list');
      await vi.waitFor(() => expect(listRows().map(([first]) => first)).not.toContain(name));
      expect(Object.keys(listed)).toHaveLength(rows);
      await vi.waitFor(() => expect(screen.getByRole('region', { name: /^Print list · products/ }))
        .toContainElement(document.activeElement as HTMLElement));
    });

  it('W27.1: quick changes run one after the other, each with the version the one before left', async () => {
    const hold = holdAnswers('PUT', `${ENTRIES_PATH}/11`);
    const { user, server, state } = await renderPrint({ listed: LISTED, before: hold.before });
    await replace(user, copiesOf('Milk'), '5{Enter}');
    await replace(user, copiesOf('Milk'), '6{Enter}');
    await settle();
    expect(server.requestsTo('PUT', `${ENTRIES_PATH}/11`)).toHaveLength(1);
    hold.open();
    await vi.waitFor(() => expect(state.entries[0]).toMatchObject({ copies: 6, version: 2 }));
    expect(screen.queryByRole('alert')).toBeNull();
    expect(copiesOf('Milk')).toHaveValue('6');
  });

  it('W27.1: when the page is shown again, the list is read again', async () => {
    const { state } = await renderPrint({ listed: LISTED });
    state.entries.push({ id: 50, version: 0, productId: 5, copies: 4 });
    document.dispatchEvent(new Event('visibilitychange'));
    await vi.waitFor(() => expect(listRows().map(([name]) => name)).toEqual(['Milk', 'Cheese', 'Salt']));
  });

  it.each([['refused by a failure of the server', () => problem(500, 'INTERNAL_ERROR')],
    ['cut off', () => Promise.reject(new TypeError('Failed to fetch'))]])(
    'W27.1, W00.7: a number whose save was %s: the field shows the saved one, and the page says so', async (_how, answer) => {
      const { user, server } = await renderPrint({ listed: LISTED });
      server.on('PUT', `${ENTRIES_PATH}/11`, answer);
      const reads = server.requestsTo('GET', PRINT_LIST_PATH).length;
      await replace(user, copiesOf('Milk'), '5{Enter}');
      expect(await list().findByRole('alert')).toHaveTextContent(/^The number of labels for “Milk” was not changed: /);
      await vi.waitFor(() => expect(copiesOf('Milk')).toHaveValue('2'));
      expect(server.requestsTo('GET', PRINT_LIST_PATH)).toHaveLength(reads + 1);
    });

  it('W27.1, W00.7: when the list cannot be read either, the page says that it does not know', async () => {
    const { user, server } = await renderPrint({ listed: LISTED });
    server.on('PUT', `${ENTRIES_PATH}/11`, () => problem(503, 'INTERNAL_ERROR'));
    server.on('GET', PRINT_LIST_PATH, () => problem(503, 'INTERNAL_ERROR'));
    await replace(user, copiesOf('Milk'), '5{Enter}');
    expect(await list().findByRole('alert')).toHaveTextContent(/^The number of labels for “Milk” may not have been changed/);
    await vi.waitFor(() => expect(copiesOf('Milk')).toHaveValue('2'));
  });

  it('W27.1, W00.7: a lost answer after which the entry is gone', async () => {
    const { user, server, state } = await renderPrint({ listed: LISTED });
    server.on('PUT', `${ENTRIES_PATH}/11`, () => {
      state.entries.splice(0, 1);
      return problem(503, 'INTERNAL_ERROR');
    });
    await replace(user, copiesOf('Milk'), '5{Enter}');
    expect(await list().findByRole('alert')).toHaveTextContent(/^“Milk” is no longer on the print list/);
  });

  it.each([['is lost', () => problem(500, 'INTERNAL_ERROR')], ['is refused', () => problem(409, 'CONCURRENT_MODIFICATION')]])(
    'W27.1: that a number was not changed is no longer said once the next one of the same entry is saved: the first %s',
    async (_how, failure) => {
      const { user, server, state } = await renderPrint({ listed: LISTED });
      const saving = server.handlerFor('PUT', `${ENTRIES_PATH}/11`);
      let fail = (): void => undefined;
      let save = (): void => undefined;
      const failed = new Promise<void>((resolve) => { fail = resolve; });
      const saved = new Promise<void>((resolve) => { save = resolve; });
      server.on('PUT', `${ENTRIES_PATH}/11`, async (request) => {
        if (server.requestsTo('PUT', `${ENTRIES_PATH}/11`).length === 1) {
          await failed;
          return failure();
        }
        await saved;
        return saving(request);
      });
      await replace(user, copiesOf('Milk'), '5{Enter}');
      await replace(user, copiesOf('Milk'), '6{Enter}');
      fail();
      expect(await list().findByRole('alert')).toHaveTextContent(/“Milk” was not changed/);
      save();
      await vi.waitFor(() => expect(state.entries[0]?.copies).toBe(6));
      await vi.waitFor(() => expect(list().queryByRole('alert')).toBeNull());
      expect(copiesOf('Milk')).toHaveValue('6');
    });

  it('W27.1: why a change failed is not hidden by the next one that waited for it', async () => {
    const hold = holdAnswers('PUT', `${ENTRIES_PATH}/11`);
    const { user, state } = await renderPrint({ listed: LISTED, before: hold.before });
    Object.assign(state.entries[0]!, { copies: 7, version: 1 });
    await replace(user, copiesOf('Milk'), '5{Enter}');
    await replace(user, copiesOf('Cheese'), '4{Enter}');
    hold.open();
    await vi.waitFor(() => expect(heading()).toBe('Print list · products: 2 · labels: 11'));
    expect(list().getByRole('alert')).toHaveTextContent(/^The entry “Milk” was not changed/);
  });

  it('W27.1, W00.7: a lost answer reads the list again; a number that was saved all the same is not called lost', async () => {
    const { user, server, state } = await renderPrint({ listed: LISTED });
    server.on('PUT', `${ENTRIES_PATH}/11`, () => {
      state.entries[0]!.copies = 5;
      return problemResponse(503, 'INTERNAL_ERROR', 'Down.');
    });
    const reads = server.requestsTo('GET', PRINT_LIST_PATH).length;
    await replace(user, copiesOf('Milk'), '5{Enter}');
    await vi.waitFor(() => expect(server.requestsTo('GET', PRINT_LIST_PATH)).toHaveLength(reads + 1));
    await vi.waitFor(() => expect(heading()).toBe('Print list · products: 2 · labels: 6'));
    expect(copiesOf('Milk')).toHaveValue('5');
    expect(list().queryByRole('alert')).toBeNull();
  });

  it('W27.1: an inactive product can be printed and is marked', async () => {
    await renderPrint({ listed: { 6: 1 } });
    expect(listRows()[0]?.[0]).toMatch(/^Crème\s+Inactive$/);
  });
});

describe('the label text of a listed product (W27.1, FM-QR-3)', () => {
  it('W27.1, FM-QR-3: is saved at the product with its version; the list and the preview follow', async () => {
    const { user, server, state } = await renderPrint({ listed: LISTED });
    await editText(user, 'Milk', 'Whole');
    await vi.waitFor(() => expect(placeNames()[0]).toBe('Label 1, row 1, column 1: Milk, printed: Whole'));
    expect(state.products.products[0]?.labelText).toBe('Milk 3.5'); // the preview shows it, nothing is saved yet
    await user.click(list().getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(button('Change the label text of Milk')).toHaveFocus());
    expect(await sent(server.requestsTo('PATCH', PRODUCTS_PATH)[0]))
      .toEqual({ products: [{ id: 1, version: 0, labelText: 'Whole' }] });
    expect(listRows()[0]?.[1]).toBe('Whole');
    expect(placeNames()[0]).toBe('Label 1, row 1, column 1: Milk, printed: Whole');
  });

  it('W27.1, FM-QR-3: an empty text is removed, the label shows the name', async () => {
    const { user, server } = await renderPrint({ listed: LISTED });
    await editText(user, 'Milk', '{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(listRows()[0]?.[1]).toBe('Milk (name)'));
    expect(await sent(server.requestsTo('PATCH', PRODUCTS_PATH)[0]))
      .toEqual({ products: [{ id: 1, version: 0, labelText: null }] });
    await vi.waitFor(() => expect(placeNames()[0]).toBe('Label 1, row 1, column 1: Milk'));
  });

  it('W27.1, W04.4: Enter alone saves nothing; Escape gives up, asking first when something was typed', async () => {
    const { user, server } = await renderPrint({ listed: LISTED });
    const field = await editText(user, 'Milk', 'Whole{Enter}');
    expect(field).toBeInTheDocument();
    await user.keyboard('{Escape}');
    const question = await screen.findByRole('alertdialog');
    await user.click(within(question).getAllByRole('button')[0]!);
    await user.click(list().getByRole('button', { name: 'Cancel' }));
    await vi.waitFor(() => expect(button('Change the label text of Milk')).toHaveFocus());
    await user.click(button('Change the label text of Milk'));
    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(button('Change the label text of Milk')).toHaveFocus());
    expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toHaveLength(0);
  });

  it('W27.1: a text that is too long stays at its field', async () => {
    const { user } = await renderPrint({ listed: LISTED });
    const field = await editText(user, 'Milk', 'x'.repeat(101));
    await user.click(list().getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(field).toHaveAccessibleDescription(/100/));
    expect(field).toHaveFocus();
  });

  it.each([['Use the current one', 'Theirs'], ['Keep mine', 'Mine']])(
    'W27.1: a product changed meanwhile: "%s"', async (answer, text) => {
      const { user, state } = await renderPrint({ listed: LISTED });
      await editText(user, 'Milk', 'Mine');
      Object.assign(state.products.products[0]!, { labelText: 'Theirs', version: 5 });
      await user.click(list().getByRole('button', { name: 'Save' }));
      await screen.findByText('Someone else has changed this product meanwhile. Its label text now: Theirs');
      await user.click(button(answer));
      if (answer === 'Keep mine') {
        await user.click(list().getByRole('button', { name: 'Save' }));
      }
      await vi.waitFor(() => expect(listRows()[0]?.[1]).toBe(text));
      expect(state.products.products[0]?.labelText).toBe(text);
    });

  it('W27.1: a product deleted while its text is edited: the text is not lost without a word', async () => {
    const { user, state } = await renderPrint({ listed: LISTED });
    await editText(user, 'Milk', 'Mine');
    state.products.products.splice(0, 1);
    await user.click(list().getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(listRows().map(([name]) => name)).toEqual(['Cheese']));
    document.dispatchEvent(new Event('visibilitychange'));
    expect(await screen.findByText('“Milk” is no longer on the print list. The label text that was not saved: Mine'))
      .toBeInTheDocument();
  });

  it('W27.1: without MASTERDATA_WRITE the text is only shown; list and print stay possible', async () => {
    const { user } = await renderPrint({ listed: LISTED, permissions: READER });
    expect(screen.queryByRole('button', { name: /^Change the label text/ })).toBeNull();
    expect(screen.getByText(/You can view it, but not change it\.$/)).toBeInTheDocument();
    await search(user, 'grocman:p:2');
    await screen.findByText('Added: Flour. Labels: 1.');
  });

  it('W27.1, W00.7: leaving with an unsaved text asks first', async () => {
    const { user, router } = await renderPrint({ listed: LISTED });
    await editText(user, 'Milk', 'Mine');
    await user.click(screen.getByRole('link', { name: 'Manage formats' }));
    await screen.findByRole('alertdialog');
    expect(router.currentRoute.value.name).toBe('labels');
  });
});

describe('"add by …" (W27.1, FM-QR-4)', () => {
  async function openDialog(options: Parameters<typeof renderPrint>[0] = {}) {
    const app = await renderPrint(options);
    await app.user.click(button('Add by …'));
    const dialog = within(await onPage(() => screen.queryByRole('dialog', { name: 'Add products by …' })));
    await pageBecomes(() => expect(within(dialog.getByRole('combobox', { name: 'Tag' })).getAllByRole('option').length)
      .toBeGreaterThan(1));
    return { ...app, dialog };
  }

  it('W27.1: by default location, as many labels as chosen; what is listed keeps its number', async () => {
    const { user, dialog, server } = await openDialog({ listed: { 1: 2 },
      arrange: ({ products }) => Object.assign(products.products[1]!, { defaultLocationId: 1 }) });
    expect(dialog.getByText('Choose at least one criterion.')).toBeInTheDocument();
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Default location' }), 'Fridge');
    await dialog.findByText('Matching products: 2');
    await replace(user, dialog.getByRole('textbox', { name: /^Labels per product/ }), '3');
    await user.click(dialog.getByRole('button', { name: 'Add' }));
    await screen.findByText('Products added: 1. Already on the list: 1.');
    expect(await sent(server.requestsTo('POST', ENTRIES_PATH)[0])).toEqual({ items: [{ productId: 2, copies: 3 }] });
    expect(copiesOf('Milk')).toHaveValue('2');
  });

  it('W27.1: product group, tag, "without barcode" and "new since" are filters of the server; only active products',
    async () => {
      const { user, dialog, server } = await openDialog({ arrange: ({ products }) => {
        products.createdAt = { 3: '2026-12-01T09:00:00Z' };
      } });
      await user.click(dialog.getByRole('checkbox', { name: 'Only without barcode' }));
      await dialog.findByText('Matching products: 4'); // not Milk, not the inactive Crème
      await user.type(dialog.getByLabelText('New since'), '2026-11-30');
      await dialog.findByText('Matching products: 1');
      expect(lastQuery(server, PRODUCTS_PATH)).toMatchObject({ active: 'true', hasBarcode: 'false',
        createdSince: '2026-11-30' });
      await user.selectOptions(dialog.getByRole('combobox', { name: 'Tag' }),
        within(dialog.getByRole('combobox', { name: 'Tag' })).getAllByRole('option')[1]!);
      const group = dialog.getByRole('combobox', { name: 'Product group' });
      await user.selectOptions(group, within(group).getAllByRole('option')[1]!);
      await vi.waitFor(() => expect(Object.keys(lastQuery(server, PRODUCTS_PATH)))
        .toEqual(expect.arrayContaining(['keyId', 'productGroupId'])));
      await user.click(dialog.getByRole('button', { name: 'Add' }));
      await dialog.findByText('Matching products: 0');
      expect(server.requestsTo('POST', ENTRIES_PATH)).toHaveLength(0);
    });

  it.each(['Product group', 'Only without barcode', 'Labels per product', 'New since', 'Close dialog'])(
    'W27.1, W04.4: a scan while the focus is on "%s" adds nothing, changes nothing and is said', async (name) => {
      const { user, dialog, server } = await openDialog();
      await user.click(dialog.getByRole('checkbox', { name: 'Only without barcode' }));
      await dialog.findByText('Matching products: 4');
      const target = name === 'Close dialog' ? dialog.getByRole('button', { name })
        : dialog.getByLabelText(new RegExp(`^${name}`), { selector: 'input, select' });
      target.focus();
      const before = (target as HTMLInputElement).value;
      const reads = server.requests.length;
      await scan(user, 'ABC 12345');
      const message = await dialog.findByText(/^The scanned code “ABC 12345” was not used\. Scanning works again once/);
      expect(message.closest('[role=status]')).not.toBeNull();
      await settle();
      expect((target as HTMLInputElement).value).toBe(before);
      expect(dialog.getByRole('checkbox', { name: 'Only without barcode' })).toBeChecked();
      expect(server.requests).toHaveLength(reads); // neither looked up nor added
      await user.click(within(message.closest('[role=status]') as HTMLElement).getByRole('button', { name: /close/i }));
      expect(dialog.queryByText(/^The scanned code/)).toBeNull();
    });

  it('W27.1, W04.4: Enter in a field does not add, only the button does; with the focus on nothing no scan is taken',
    async () => {
      const { user, dialog, server } = await openDialog();
      await user.click(dialog.getByRole('checkbox', { name: 'Only without barcode' }));
      await dialog.findByText('Matching products: 4');
      await replace(user, dialog.getByRole('textbox', { name: /^Labels per product/ }), '3{Enter}');
      (document.activeElement as HTMLElement).blur();
      await scan(user, '4001234567893');
      await dialog.findByText(/^The scanned code “4001234567893” was not used/);
      await settle();
      expect(server.requestsTo('POST', ENTRIES_PATH)).toHaveLength(0);
      expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(0);
      dialog.getByRole('button', { name: 'Add' }).focus();
      await user.keyboard('{Enter}');
      await screen.findByText('Products added: 4. Already on the list: 0.');
    });

  it('W27.1: nothing chosen adds nothing', async () => {
    const { user, dialog, server } = await openDialog();
    await user.click(dialog.getByRole('button', { name: 'Add' }));
    expect(dialog.getByRole('combobox', { name: 'Product group' })).toHaveFocus();
    expect(server.requestsTo('POST', ENTRIES_PATH)).toHaveLength(0);
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('W27.1: more products than the list holds are not added', async () => {
    const { user, dialog, server } = await openDialog({ arrange: ({ products }) => {
      const [milk] = products.products;
      products.products.push(...Array.from({ length: 501 }, (_none, index) => ({ ...milk!, id: 1000 + index })));
    } });
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Default location' }), 'Fridge');
    await dialog.findByText('Matching products: 502. The print list holds at most 500; please narrow the choice.');
    await user.click(dialog.getByRole('button', { name: 'Add' }));
    await settle();
    expect(server.requestsTo('POST', ENTRIES_PATH)).toHaveLength(0);
  });

  it('W27.1, FM-QR-4: a list that is full says so in the dialog', async () => {
    const { user, dialog } = await openDialog({ arrange: (state) => {
      const [milk] = state.products.products;
      state.products.products.push(...Array.from({ length: 500 }, (_none, index) => ({ ...milk!, id: 1000 + index,
        name: `Jam ${index}`, defaultLocationId: 2 })));
      state.entries = Array.from({ length: 500 }, (_none, index) => ({ id: 5000 + index, version: 0,
        productId: 1000 + index, copies: 1 }));
    } });
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Default location' }), 'Fridge');
    await dialog.findByText('Matching products: 1');
    await user.click(dialog.getByRole('button', { name: 'Add' }));
    expect(await dialog.findByText(/The print list holds at most 500 products\./)).toBeInTheDocument();
  });

  it('W27.1: choices or a count that cannot be read are said', async () => {
    const { user, dialog, server } = await openDialog({ before: (fake) => {
      fake.on('GET', '/api/v1/locations', () => problem(500, 'INTERNAL_ERROR'));
    } });
    expect(await dialog.findByText(/^The choices could not be loaded: Default location/)).toBeInTheDocument();
    server.on('GET', PRODUCTS_PATH, () => problem(500, 'INTERNAL_ERROR'));
    await user.click(dialog.getByRole('checkbox', { name: 'Only without barcode' }));
    expect(await dialog.findByText('The products could not be counted.')).toBeInTheDocument();
  });
});
