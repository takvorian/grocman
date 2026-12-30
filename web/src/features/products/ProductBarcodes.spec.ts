import { screen, within } from '@testing-library/vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { showPageNotice } from '@/shared/composables/pageNotices';
import { textKey } from '@/shared/i18n';
import { settle } from '@/test/app';
import type { FakeServer } from '@/test/fakeServer';
import { appeared, attributeSet, onPage, pageBecomes, pageHas, removed, titleShown } from '@/test/events';
import { answerDeletion, chooseAction, holdAnswers, plain, replace, rowsOf, sent, type User } from '@/test/pageActions';
import {
  button, choice, expectFocusOnPage, listPart, READER, renderProduct, type ProductPageOptions,
} from '@/test/products/productPages';
import { PRODUCTS_PATH, type ProductsState } from '@/test/products/productsServer';

const MILK = '4001234567893';
const TAB = 'Barcodes';
const rows = () => rowsOf(within(listPart(TAB)).getByRole('table')).map((cells) => cells.join(' | '));
/** The list is a part of a page loaded lazily: waits for its rows themselves, not for a deadline. */
const listed = (...expected: string[]) => pageHas(() => {
  const shown = plain(document.querySelector('.product-barcodes table')?.textContent);
  return expected.every((part) => shown.includes(part)) || undefined;
});
const barcodesOf = (id: number) => `${PRODUCTS_PATH}/${id}/barcodes`;
const region = () => listPart(TAB);

async function open(id: number, name: string, options: ProductPageOptions = {}, more = '') {
  const app = await renderProduct(id, name, options);
  await app.router.push(`/products/${id}?tab=barcodes${more}`);
  await appeared('.product-barcodes tbody tr');
  await settle();
  return app;
}

async function openNew(user: User, product: string) {
  await user.click(button('Add barcode'));
  const element = await onPage(() => screen.queryByRole('dialog', { name: `New barcode for “${product}”` }));
  const dialog = within(element);
  await pageBecomes(() => expect(within(dialog.getByRole('combobox', { name: 'Unit' })).getAllByRole('option').length)
    .toBeGreaterThan(3));
  await pageBecomes(() => expect(within(dialog.getByRole('combobox', { name: 'Store' })).getAllByRole('option').length)
    .toBeGreaterThan(2));
  return { element, dialog, code: dialog.getByRole('textbox', { name: 'Barcode' }),
    amount: dialog.getByRole('textbox', { name: 'Amount' }), unit: dialog.getByRole('combobox', { name: 'Unit' }),
    save: () => user.click(dialog.getByRole('button', { name: 'Save' })) };
}

/** How fast the keys follow each other: a hand scanner or a person. Between the two some time passes. */
let keyGap = 0;
let keyTime = 0;
const PAUSE = 1000;
function keysEvery(milliseconds: number): void {
  keyGap = milliseconds;
  keyTime += PAUSE;
  vi.spyOn(Event.prototype, 'timeStamp', 'get').mockImplementation(() => (keyTime += keyGap));
}
/** One pause, for example of a scanner that stalls. */
function pause(milliseconds: number): void {
  keyTime += milliseconds;
}
const STALL = 70;
const SCANNER = 1;
const PERSON = 200;
afterEach(() => vi.restoreAllMocks());

/** Every request that changes something. */
const changesSent = (server: FakeServer) => server.requests.filter(({ method, url }) => method !== 'GET'
  && url.includes('/products'));

/** Butter: counted in pieces, without purchase unit, its package holds 250 g (D40 (e)). */
function butter({ products, barcodes }: ProductsState): void {
  products[1] = { ...products[1]!, name: 'Butter', stockUnitId: 8 };
  barcodes.push({ id: 13, version: 0, productId: 2, barcode: '4000000000013', amount: 250, unitId: 1 });
}

describe('the barcodes of a product (W04.4, FM-P-4)', () => {
  it('W04.4: content, conversion or why there is none, store, last price and note', async () => {
    await open(1, 'Milk', {}, '&barcode=11');
    await listed(MILK, 'MILK-2');
    const [first, second] = rows();
    expect(first).toContain('1,000 ml');
    expect(first).toContain('1 Package = 1,000 ml');
    expect(first).toContain('ALDI');
    expect(first).toContain('1.19');
    expect(second).toContain('None: No content given');
    expect(second).toContain('From the farm');
    expect(screen.queryByText(/cannot be converted into the stock unit/)).not.toBeInTheDocument();
  });

  it('W04.4, W04.3: the row the address names is marked, no other', async () => {
    await open(1, 'Milk', {}, '&barcode=11');
    await listed(MILK, 'MILK-2');
    const marked = within(region()).getAllByRole('row').filter((row) => row.classList.contains('data-table__row--selected'));
    expect(marked).toHaveLength(1);
    expect(marked[0]).toHaveTextContent(MILK);
  });

  it('W04.4: a hand scanner types the code and sends Enter: nothing is saved, Tab leads to the content', async () => {
    keysEvery(SCANNER);
    const { user, server, state } = await open(2, 'Flour');
    const { element, code, amount, unit, save } = await openNew(user, 'Flour');
    await user.click(code);
    await user.keyboard('40 0000 0000 020{Enter}');
    await settle();
    expect(code).toHaveFocus();
    expect(server.requestsTo('POST', barcodesOf(2))).toHaveLength(0);
    await user.tab();
    expect(amount).toHaveFocus();
    await user.type(amount, '500');
    await user.selectOptions(unit, 'Gram');
    await user.selectOptions(within(element).getByRole('combobox', { name: 'Store' }), 'REWE');
    await user.type(within(element).getByRole('textbox', { name: 'Last price' }), '0.79');
    await save();
    await listed('4000000000020', '500 g');
    expect(await sent(server.requestsTo('POST', barcodesOf(2)).at(-1)))
      .toEqual({ barcode: '4000000000020', amount: 500, unitId: 1, storeId: 2, lastPrice: 0.79 });
    expect(state.barcodes.at(-1)).toMatchObject({ productId: 2, barcode: '4000000000020' });
    await vi.waitFor(() => expect(screen.getAllByRole('tab').map((tab) => plain(tab.textContent))[2]).toBe('Barcodes (1)'));
    await expectFocusOnPage();
  });

  it('W04.4, Q-SEC-7: a code that is none is refused at once, asks nobody and is replaced by the next scan', async () => {
    const { user, server } = await open(2, 'Flour');
    const { code } = await openNew(user, 'Flour');
    await user.type(code, 'a/../b{Enter}');
    await settle();
    expect(code).toHaveFocus();
    expect(code).toBeInvalid();
    expect(code).toHaveAccessibleDescription(/at most 64 characters/);
    expect(server.requests.some(({ url }) => url.includes('/api/v1/barcodes/'))).toBe(false);
    await user.keyboard('4000000000020{Enter}');
    expect(code).toHaveValue('4000000000020');
    await vi.waitFor(() => expect(server.requestsTo('GET', '/api/v1/barcodes/4000000000020')).toHaveLength(1));
  });

  it('W04.4, FM-P-4: the second of two scans replaces the first; nothing else changes and nothing is saved', async () => {
    keysEvery(SCANNER);
    const { user, server } = await open(1, 'Milk');
    await listed(MILK);
    const { element, code, amount, unit } = await openNew(user, 'Milk');
    await user.click(code);
    await user.keyboard('40000001{Enter}40000002{Enter}');
    await settle();
    expect(code).toHaveValue('40000002');
    expect(code).toHaveFocus();
    expect((code as HTMLInputElement).selectionEnd).toBe(8);
    expect((code as HTMLInputElement).selectionStart).toBe(0);
    expect(amount).toHaveValue('');
    expect(unit).toHaveValue('');
    expect(element).toBeInTheDocument();
    expect(changesSent(server)).toHaveLength(0);
  });

  it('W04.4, FM-P-4: two scans into the code of a saved barcode do not reach its content', async () => {
    keysEvery(SCANNER);
    const { user, server } = await open(1, 'Milk');
    await listed(MILK);
    await chooseAction(user, region(), MILK, 'Edit');
    const dialog = within(await screen.findByRole('dialog', { name: 'Edit barcode of “Milk”' }));
    const code = dialog.getByRole('textbox', { name: 'Barcode' });
    await user.click(code); // the cursor stands behind the old code
    await user.keyboard('40000001{Enter}40000002{Enter}');
    await settle();
    expect(code).toHaveValue('40000002');
    expect(dialog.getByRole('textbox', { name: 'Amount' })).toHaveValue('1000');
    expect(changesSent(server)).toHaveLength(0);
  });

  it.each<[string, () => void]>([
    ['nothing', () => (document.activeElement as HTMLElement).blur()],
    ['the button of a notice beside the dialog', () => within(document.querySelector<HTMLElement>('.notice-area') as HTMLElement).getByRole('button').focus()],
  ])('W04.4, Q-UX-1: a scan with the focus on %s goes to the code and presses nothing', async (_place, leave) => {
    keysEvery(SCANNER);
    const { user, server } = await open(2, 'Flour');
    const { code } = await openNew(user, 'Flour');
    showPageNotice({ key: textKey('web.labels.add.lost'), args: [] }, 'information');
    const notice = await onPage(() => screen.queryByText(/^The server did not answer/));
    leave();
    await user.keyboard('4000000000020{Enter}');
    await pageBecomes(() => expect(code).toHaveValue('4000000000020'));
    expect(code).toHaveFocus();
    expect(notice).toBeInTheDocument();
    expect(changesSent(server)).toHaveLength(0);
  });

  it.each(['Amount', 'Last price', 'Note', 'Unit', 'Save'])(
    'W04.4, FM-P-4: a scan while the focus is on "%s" goes to the code and changes and saves nothing else', async (name) => {
      keysEvery(PERSON);
      const { user, server } = await open(2, 'Flour');
      const { element, code, amount, unit } = await openNew(user, 'Flour');
      await user.type(code, '40000001');
      await user.type(amount, '500');
      await user.selectOptions(unit, 'Gram');
      const target = name === 'Save' ? within(element).getByRole('button', { name })
        : within(element).getByLabelText(name, { selector: 'input, select, textarea' });
      target.focus();
      const before = target === amount ? '500' : (target as HTMLInputElement).value;
      keysEvery(SCANNER);
      await user.keyboard('4000 0002{Enter}');
      await settle();
      expect(code).toHaveValue('4000 0002');
      expect(code).toHaveFocus();
      expect((target as HTMLInputElement).value).toBe(before);
      expect(amount).toHaveValue('500');
      expect(unit).toHaveDisplayValue('Gram');
      expect(element).toBeInTheDocument();
      expect(changesSent(server)).toHaveLength(0);
    });

  /** A new barcode of the flour with 500 g, typed by hand; the scanner comes next. */
  async function openFilled(options: ProductPageOptions = {}) {
    keysEvery(PERSON);
    const app = await open(2, 'Flour', options);
    const opened = await openNew(app.user, 'Flour');
    const field = (name: string) => within(opened.element).getByLabelText<HTMLInputElement>(name,
      { selector: 'input, select, textarea' });
    await app.user.type(opened.code, '40000001');
    await app.user.type(opened.amount, '500');
    await app.user.selectOptions(opened.unit, 'Gram');
    keysEvery(SCANNER);
    const contents = () => ['Barcode', 'Amount', 'Unit', 'Store', 'Last price', 'Note'].map((name) => field(name).value);
    return { ...app, ...opened, field, contents };
  }
  const FILLED = ['40000001', '500', '1', '', '', ''];
  const NOTE_FIELD = 5;
  const AMOUNT_FIELD = 1;
  const CODE = '4001111111116';

  it.each([
    ['Note', 'after the 4th key', 4], ['Note', 'before the last key', 12], ['Note', 'before Enter', 13],
    ['Amount', 'after the 4th key', 4], ['Amount', 'before the last key', 12], ['Amount', 'before Enter', 13],
  ])('W04.4, FM-P-4: a scan into "%s" that stalls %s stays where it was typed: no part of it is the code', async (name, _where, at) => {
    const { user, server, field, contents, element } = await openFilled();
    field(name).focus();
    await user.keyboard(CODE.slice(0, at));
    pause(STALL);
    await user.keyboard(`${CODE.slice(at)}{Enter}`);
    await settle();
    const expected = [...FILLED];
    expected[name === 'Note' ? NOTE_FIELD : AMOUNT_FIELD] = name === 'Note' ? `${CODE}\n` : `500${CODE}`;
    expect(contents()).toEqual(expected);
    expect(element).toBeInTheDocument();
    expect(changesSent(server)).toHaveLength(0);
  });

  it.each(['Save', 'Cancel', 'Close dialog'])('W04.4, FM-P-4: a scan on the button "%s" does not press it, also when it stalls', async (name) => {
    const { user, server, element, contents } = await openFilled();
    const target = within(element).getByRole('button', { name });
    target.focus();
    await user.keyboard('4001 11');
    pause(STALL);
    await user.keyboard('1 1111116{Enter}');
    await settle();
    expect(contents()).toEqual(FILLED);
    expect(target).toHaveFocus();
    pause(PAUSE);
    await user.keyboard(`${CODE}{Enter}`);
    await settle();
    expect(contents()).toEqual([CODE, ...FILLED.slice(1)]);
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
    expect(element).toBeInTheDocument();
    expect(changesSent(server)).toHaveLength(0);
  });

  it.each([['textbox', 'Barcode'], ['textbox', 'Note'], ['button', 'Save'], ['button', 'Cancel']])(
    'W04.4, FM-P-4: a scanned code with a space on the %s "%s" is taken whole and presses nothing', async (role, name) => {
      const { user, server, element, contents } = await openFilled();
      within(element).getByRole(role, { name }).focus();
      await user.keyboard('ABC 12345{Enter}');
      await settle();
      expect(contents()).toEqual(['ABC 12345', ...FILLED.slice(1)]);
      expect(within(element).getByRole('textbox', { name: 'Barcode' })).toHaveFocus();
      expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
      expect(element).toBeInTheDocument();
      expect(changesSent(server)).toHaveLength(0);
    });

  it('W04.4, FM-P-4: a scan shortly after a key typed by hand is not taken', async () => {
    const { user, server, field, contents } = await openFilled();
    field('Note').focus();
    await user.keyboard('a');
    pause(STALL);
    await user.keyboard(`${CODE}{Enter}`);
    await settle();
    expect(contents()).toEqual([...FILLED.slice(0, NOTE_FIELD), `a${CODE}\n`]);
    expect(changesSent(server)).toHaveLength(0);
  });

  it.each(['Barcode', 'Amount', 'Note'])(
    'W04.4, FM-P-4: a scan 300 ms after another into "%s" replaces its code, nothing stays in the field', async (name) => {
      const { user, server, field, contents } = await openFilled();
      field(name).focus();
      await user.keyboard('40000002{Enter}');
      await settle();
      field(name).focus();
      pause(300);
      await user.keyboard(`${CODE}{Enter}`);
      await settle();
      expect(contents()).toEqual([CODE, ...FILLED.slice(1)]);
      expect(changesSent(server)).toHaveLength(0);
    });

  it('W04.4, FM-P-4: a scan replaces a code typed by hand and not looked up', async () => {
    const { user, server, code, contents } = await openFilled();
    keysEvery(PERSON);
    await replace(user, code, '12');
    keysEvery(SCANNER);
    await user.keyboard(`${CODE}{Enter}`);
    await settle();
    expect(contents()).toEqual([CODE, ...FILLED.slice(1)]);
    expect(code).toHaveFocus();
    expect(changesSent(server)).toHaveLength(0);
  });

  it('W04.4, FM-P-4: a scan behind the code of a saved barcode replaces it', async () => {
    keysEvery(SCANNER);
    const { user, server } = await open(1, 'Milk');
    await listed(MILK);
    await chooseAction(user, region(), MILK, 'Edit');
    const dialog = within(await screen.findByRole('dialog', { name: 'Edit barcode of “Milk”' }));
    const code = dialog.getByRole('textbox', { name: 'Barcode' });
    await user.click(code);
    pause(PAUSE);
    await user.keyboard('40000001{Enter}');
    await settle();
    expect(code).toHaveValue('40000001');
    expect(dialog.getByRole('textbox', { name: 'Amount' })).toHaveValue('1000');
    expect(changesSent(server)).toHaveLength(0);
  });

  it('W04.4, FM-P-4: a scan into an amount that is no number leaves exactly what was typed', async () => {
    const { user, server, amount, contents } = await openFilled();
    keysEvery(PERSON);
    await replace(user, amount, '5x');
    keysEvery(SCANNER);
    await user.keyboard('40000002{Enter}');
    await settle();
    expect(contents()).toEqual(['40000002', '5x', '1', '', '', '']);
    expect(amount).toBeInvalid();
    expect(changesSent(server)).toHaveLength(0);
  });

  it.each(['Barcode', 'Amount', 'Unit', 'Last price', 'Note'])(
    'W04.4, W00.7: while a save runs, keys change nothing in "%s", scanned or typed', async (name) => {
      const answers = holdAnswers('POST', barcodesOf(2));
      const { user, server, element, field, contents, save } = await openFilled({ arrange: ({ barcodes }, before) => {
        barcodes.push({ id: 90, version: 0, productId: 3, barcode: '40000001' });
        answers.before(before);
      } });
      await save();
      field(name).focus();
      pause(PAUSE);
      await user.keyboard('40000002{Enter}');
      keysEvery(PERSON);
      await user.keyboard('4{Backspace}k{ArrowDown}');
      keysEvery(SCANNER);
      await user.keyboard('4000');
      answers.open(); // in the middle of a scan
      expect(await within(element).findByRole('link', { name: 'Go to “Cheese”' })).toBeInTheDocument();
      await settle();
      await user.keyboard('0002{Enter}');
      await settle();
      expect(contents()).toEqual(FILLED);
      expect(changesSent(server)).toHaveLength(1);
      field('Note').focus();
      keysEvery(PERSON);
      await user.keyboard('ok');
      expect(contents()).toEqual([...FILLED.slice(0, NOTE_FIELD), 'ok']);
    });

  it('W04.4: a scan made while the barcode is saved is said to be unused, also once the dialog has closed', async () => {
    const answers = holdAnswers('POST', barcodesOf(2));
    const { user, server, element, field, save } = await openFilled({ arrange: (_state, before) => answers.before(before) });
    await save();
    field('Note').focus();
    pause(PAUSE);
    keysEvery(SCANNER);
    await user.keyboard('40000009{Enter}');
    const notice = await onPage(() => screen.queryByText('The scanned code “40000009” was not used: nothing is scanned here at the moment.'));
    answers.open();
    await removed(element);
    expect(notice).toBeInTheDocument();
    expect(changesSent(server)).toHaveLength(1);
  });

  it('W04.4: Enter typed by hand saves from no field, the button does', async () => {
    keysEvery(PERSON);
    const { user, server } = await open(2, 'Flour');
    const { element, code, amount, unit } = await openNew(user, 'Flour');
    await user.type(code, '40000001{Enter}');
    await user.type(amount, '500{Enter}');
    await user.selectOptions(unit, 'Gram');
    await user.type(within(element).getByRole('textbox', { name: 'Last price' }), '1{Enter}');
    await user.type(within(element).getByRole('textbox', { name: 'Note' }), 'a{Enter}b');
    await settle();
    expect(changesSent(server)).toHaveLength(0);
    within(element).getByRole('button', { name: 'Save' }).focus();
    await user.keyboard('{Enter}');
    await listed('40000001');
    expect(await sent(changesSent(server)[0])).toEqual({ barcode: '40000001', amount: 500, unitId: 1, lastPrice: 1, note: 'a\nb' });
  });

  it('W04.4, FM-P-4: the code of a printed label is refused at the field, without a request', async () => {
    const { user, server } = await open(2, 'Flour');
    const { code } = await openNew(user, 'Flour');
    await user.type(code, 'grocman:p:1{Enter}');
    await settle();
    expect(code).toHaveAccessibleDescription(/This is the code of a printed label, not a barcode/);
    expect(server.requests.some(({ url }) => url.includes('/api/v1/barcodes/'))).toBe(false);
  });

  it('W04.4, Q-SEC-7: special characters of a code arrive percent-encoded', async () => {
    const { user, server } = await open(2, 'Flour');
    const { code } = await openNew(user, 'Flour');
    await user.type(code, 'A?b#c&d{Enter}');
    await vi.waitFor(() => expect(server.requests.some(({ url }) => url.endsWith('/api/v1/barcodes/A%3Fb%23c%26d'))).toBe(true));
  });

  it('W04.4: a code of another product leads there, also written with leading zeros', async () => {
    const { user } = await open(2, 'Flour');
    const { element, code } = await openNew(user, 'Flour');
    await user.type(code, `0${MILK}{Enter}`);
    expect(await within(element).findByText(/This barcode belongs to “Milk”/)).toBeInTheDocument();
    await user.click(within(element).getByRole('link', { name: 'Go to “Milk”' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    expect(await titleShown('Milk')).toBeInTheDocument();
    await listed(MILK);
  });

  it('W04.4: a code taken only when saving is said at the field, with the way to the product', async () => {
    const { user, state } = await open(2, 'Flour');
    const { element, code, save } = await openNew(user, 'Flour');
    await user.type(code, '4000000000099{Enter}');
    await settle();
    state.barcodes.push({ id: 90, version: 0, productId: 3, barcode: '4000000000099' });
    await save();
    await attributeSet(code, 'aria-invalid', 'true'); // the answer takes as long as it takes: wait for the mark itself
    expect(await within(element).findByRole('link', { name: 'Go to “Cheese”' })).toBeInTheDocument();
    await replace(user, code, '4000000000098');
    expect(within(element).queryByRole('link', { name: 'Go to “Cheese”' })).not.toBeInTheDocument();
  });

  it('W04.4: a code the product has already says so', async () => {
    const { user } = await open(1, 'Milk');
    await listed(MILK);
    const { element, code } = await openNew(user, 'Milk');
    await user.type(code, 'milk-2{Enter}');
    expect(await within(element).findByText('This product already has this barcode.')).toBeInTheDocument();
  });

  it('W04.4: the edited barcode is no obstacle to itself, also when written differently', async () => {
    const { user, server } = await open(1, 'Milk');
    await listed(MILK);
    await chooseAction(user, region(), MILK, 'Edit');
    const element = await screen.findByRole('dialog', { name: 'Edit barcode of “Milk”' });
    const code = within(element).getByRole('textbox', { name: 'Barcode' });
    await replace(user, code, `0${MILK}{Enter}`);
    await vi.waitFor(() => expect(server.requestsTo('GET', `/api/v1/barcodes/0${MILK}`)).toHaveLength(1));
    await settle();
    expect(within(element).queryByText('This product already has this barcode.')).not.toBeInTheDocument();
    await replace(user, code, 'MILK-2{Enter}'); // while another one is
    expect(await within(element).findByText('This product already has this barcode.')).toBeInTheDocument();
  });

  it('W04.4: the answer about a code changed meanwhile is not shown', async () => {
    const answers = holdAnswers('GET', `/api/v1/barcodes/${MILK}`);
    const { user } = await open(2, 'Flour', { arrange: (_state, server) => answers.before(server) });
    const { element, code } = await openNew(user, 'Flour');
    await user.type(code, `${MILK}{Enter}`);
    await replace(user, code, '4000000000020');
    answers.open();
    await settle();
    expect(within(element).queryByText(/This barcode belongs to/)).not.toBeInTheDocument();
  });

  it('W04.4, FM-P-4: changing one sends everything it has, so that nothing is cleared', async () => {
    const { user, server, state } = await open(1, 'Milk', { arrange: ({ barcodes }) => {
      barcodes[0]!.note = 'From the farm'; // now it has a value everywhere
    } });
    await listed(MILK);
    await chooseAction(user, region(), MILK, 'Edit');
    const element = await screen.findByRole('dialog', { name: 'Edit barcode of “Milk”' });
    const amount = within(element).getByRole('textbox', { name: 'Amount' });
    await vi.waitFor(() => expect(within(element).getByRole('combobox', { name: 'Store' })).toHaveDisplayValue('ALDI'));
    await replace(user, amount, '1500');
    await user.click(within(element).getByRole('button', { name: 'Save' }));
    await listed('1 Package = 1,500 ml');
    expect(await sent(server.requestsTo('PUT', `${barcodesOf(1)}/11`).at(-1)))
      .toEqual({ barcode: MILK, amount: 1500, unitId: 3, storeId: 1, lastPrice: 1.19, note: 'From the farm', version: 0 });
    expect(state.barcodes[0]).toMatchObject({ lastPrice: 1.19, amount: 1500, note: 'From the farm' });
  });

  it('W04.4, W00.7: one changed by someone else is reloaded into the dialog', async () => {
    const { user, state } = await open(1, 'Milk');
    await listed(MILK);
    await chooseAction(user, region(), MILK, 'Edit');
    const element = await screen.findByRole('dialog', { name: 'Edit barcode of “Milk”' });
    Object.assign(state.barcodes[0]!, { version: 1, amount: 900 });
    await user.type(within(element).getByRole('textbox', { name: 'Note' }), 'x');
    await user.click(within(element).getByRole('button', { name: 'Save' }));
    await user.click(await within(element).findByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(within(element).getByRole('textbox', { name: 'Amount' })).toHaveValue('900'));
    await listed('900 ml');
  });

  it('W04.4, D40 (d): amount and unit belong together', async () => {
    const { user, server } = await open(2, 'Flour');
    const { code, amount, unit, save } = await openNew(user, 'Flour');
    await user.type(code, '4000000000020');
    await user.type(amount, '5');
    await save();
    expect(unit).toBeInvalid();
    expect(unit).toHaveAccessibleDescription(/both an amount and a unit/);
    await user.clear(amount);
    expect(unit).toBeValid();
    await user.selectOptions(unit, 'Gram');
    await save();
    expect(amount).toBeInvalid();
    expect(server.requestsTo('POST', barcodesOf(2))).toHaveLength(0);
  });

  it('W04.4: a store deactivated by someone else is refused at its field, the input stays', async () => {
    const { user, state } = await open(2, 'Flour');
    const { element, code, save } = await openNew(user, 'Flour');
    const store = within(element).getByRole('combobox', { name: 'Store' });
    await user.type(code, '4000000000020');
    await user.selectOptions(store, 'REWE');
    state.stores.stores.find(({ name }) => name === 'REWE')!.active = false;
    await save();
    await vi.waitFor(() => expect(store).toHaveDisplayValue('REWE (inactive)'));
    expect(store).toBeInvalid();
    expect(code).toHaveValue('4000000000020');
  });

  it('W04.4, FM-P-4: deleting names the conversion that goes with it', async () => {
    const { user, state } = await open(1, 'Milk');
    await listed(MILK);
    await chooseAction(user, region(), MILK, 'Delete');
    expect(await screen.findByText(/and the conversion that follows from its content/)).toBeInTheDocument();
    await answerDeletion(user, MILK);
    await vi.waitFor(() => expect(rows()).toHaveLength(1));
    expect(state.locations.units.conversions.some(({ scope }) => scope === 'BARCODE')).toBe(false);
    await vi.waitFor(() => expect(screen.getAllByRole('tab').map((tab) => plain(tab.textContent))).toEqual(
      ['Master data', 'Units & conversions (0)', 'Barcodes (1)', 'State changes (0)', 'Prices', 'QR code']));
    await expectFocusOnPage();
  });

  it('D40 (e): without purchase unit and package unit the note leads to the purchase unit', async () => {
    const { user } = await open(2, 'Butter', { arrange: butter });
    await listed('None: The product has no purchase unit');
    expect(await screen.findByText(/cannot be converted into the stock unit “Piece”/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Create a conversion' })).toHaveAttribute('href', '/products/2?tab=conversions');
    await user.click(screen.getByRole('link', { name: 'Choose the purchase unit' }));
    await vi.waitFor(() => expect(choice('Purchase unit')).toHaveFocus());
  });

  it('D40 (e): a conversion of the product is enough, then there is no note', async () => {
    await open(2, 'Butter', { arrange: (state) => {
      butter(state);
      state.locations.units.conversions.push({ id: 60, version: 0, scope: 'PRODUCT', productId: 2, fromUnitId: 8,
        factor: 250, toUnitId: 1 });
    } });
    await listed('None: The product has no purchase unit');
    expect(screen.queryByText(/cannot be converted into the stock unit/)).not.toBeInTheDocument();
  });

  it('D40 (e): a content in the package unit itself, or a purchase unit that is a measure, is named as the reason',
    async () => {
      await open(1, 'Milk', { arrange: ({ products, barcodes, locations }) => {
        products[0]!.purchaseUnitId = 2;
        locations.units.conversions = locations.units.conversions.filter(({ scope }) => scope !== 'BARCODE');
        barcodes[1] = { ...barcodes[1]!, amount: 1, unitId: 2 };
      } });
      await listed('The purchase unit “Kilogram” is a measure', 'The content is given in “Kilogram”');
    });

  it.each([['the purchase unit was a measure', (state: ProductsState) => {
    state.products[1]!.purchaseUnitId = 4;
  }], ['the stock unit was counted', (state: ProductsState) => {
    state.products[1]!.stockUnitId = 4;
  }]])('FM-P-4, D40 (e): %s when the barcode was saved, now it is a package: saving again helps', async (_when, change) => {
    const { user } = await open(2, 'Flour', { arrange: (state) => {
      change(state); // unit 4 is a package today; the barcode has no conversion yet
      state.barcodes.push({ id: 13, version: 0, productId: 2, barcode: '4000000000013', amount: 400, unitId: 1 });
    } });
    await listed('None yet: It is created when the barcode is saved again');
    await settle();
    expect(region()).not.toHaveTextContent(/is a measure|no purchase unit|cannot be converted/);
    await chooseAction(user, region(), '4000000000013', 'Edit');
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Save' }));
    await listed('1 Package = 400 g');
  });

  it('D40 (e): the note is about every barcode of the product: the same on each page, and an export changes nothing',
    async () => {
      const NOTE = /cannot be converted into the stock unit “Piece”/;
      const { user } = await open(2, 'Butter', { arrange: (state) => {
        butter(state);
        state.barcodes.splice(-1);
        for (let id = 1000; id < 1030; id += 1) {
          state.barcodes.push({ id, version: 0, productId: 2, barcode: `B${id}`,
            ...(id < 1028 ? {} : { amount: 250, unitId: 1 }) });
        }
      } });
      await listed('B1000');
      expect(region()).not.toHaveTextContent('250 g');
      expect(await screen.findByText(NOTE)).toBeInTheDocument();
      await user.click(within(region()).getByRole('button', { name: 'Next page' }));
      await listed('B1029');
      expect(screen.getByText(NOTE)).toBeInTheDocument();
      await user.click(within(region()).getByRole('button', { name: 'Previous page' }));
      await listed('B1000');
      await user.click(within(region()).getByRole('button', { name: 'Export CSV' }));
      await settle();
      expect(screen.getByText(NOTE)).toBeInTheDocument();
    });

  it('D40 (e), FM-U-4: a content whose conversion is only out of range has a way, so there is no note', async () => {
    const { server } = await open(2, 'Butter', { arrange: (state) => {
      butter(state);
      state.locations.units.conversions.push({ id: 60, version: 0, scope: 'PRODUCT', productId: 2, fromUnitId: 8,
        factor: 1e9, toUnitId: 1 });
    } });
    await vi.waitFor(() => expect(server.requestsTo('GET', '/api/v1/unit-conversions/resolve')).toHaveLength(1));
    await settle();
    expect(screen.queryByText(/cannot be converted into the stock unit/)).not.toBeInTheDocument();
  });

  it('W04.4, W00.7: when the check for the note fails, that is said and tried again', async () => {
    let fails = true;
    const { user } = await open(2, 'Butter', { arrange: (state, server) => {
      butter(state);
      const path = '/api/v1/unit-conversions/resolve';
      const answer = server.handlerFor('GET', path);
      server.on('GET', path, (request) => (fails ? new Response('', { status: 503 }) : answer(request)));
    } });
    expect(await screen.findByText(/It could not be checked whether/)).toBeInTheDocument();
    fails = false;
    await user.click(button('Try again'));
    expect(await screen.findByText(/cannot be converted into the stock unit “Piece”/)).toBeInTheDocument();
    await expectFocusOnPage();
  });

  it('W04.4, FM-P-4: a new version of the product while the tab is open: the barcodes are read again', async () => {
    const { user, state } = await open(1, 'Milk');
    await listed(MILK);
    state.barcodes.push({ id: 90, version: 0, productId: 1, barcode: '4000000000099' });
    await user.click(button('Deactivate'));
    await listed('4000000000099');
  });

  it.each(['new', 'changed'])('W04.4, W00.7: a %s barcode whose answer was lost: after giving up, list and number are read again',
    async (kind) => {
      const { user, server } = await open(1, 'Milk');
      await listed(MILK);
      const [method, path] = kind === 'new' ? ['POST', barcodesOf(1)] : ['PUT', `${barcodesOf(1)}/11`];
      const answer = server.handlerFor(method, path);
      let isLost = true;
      server.on(method, path, async (request) => {
        const real = await answer(request); // it was saved
        const response = isLost ? new Response('', { status: 503 }) : real;
        isLost = false;
        return response;
      });
      let dialog;
      if (kind === 'new') {
        const opened = await openNew(user, 'Milk');
        dialog = opened.dialog;
        await user.type(opened.code, '4000000000099');
      } else {
        await chooseAction(user, region(), MILK, 'Edit');
        dialog = within(await screen.findByRole('dialog', { name: 'Edit barcode of “Milk”' }));
        await replace(user, dialog.getByRole('textbox', { name: 'Barcode' }), '4000000000099');
      }
      await user.click(dialog.getByRole('button', { name: 'Save' }));
      await settle();
      if (kind === 'new') { // a second attempt is refused, because the first was saved
        await user.click(dialog.getByRole('button', { name: 'Save' }));
        expect(await dialog.findByText('This product already has this barcode.')).toBeInTheDocument();
        await settle();
      }
      await user.click(dialog.getByRole('button', { name: 'Cancel' }));
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
      await listed('4000000000099');
      const count = kind === 'new' ? 3 : 2;
      await vi.waitFor(() => expect(plain(screen.getAllByRole('tab')[2]?.textContent)).toBe(`Barcodes (${count})`));
      await expectFocusOnPage();
    });

  it('W04.1, W04.4, W00.7: after a lost answer the numbers are read again also when the user leaves for another tab', async () => {
    const { user, server, router } = await open(1, 'Milk');
    await listed(MILK);
    const answer = server.handlerFor('POST', barcodesOf(1));
    server.on('POST', barcodesOf(1), async (request) => {
      await answer(request);
      return new Response('', { status: 503 });
    });
    const { code, save } = await openNew(user, 'Milk');
    await user.type(code, '4000000000099');
    await save();
    await settle();
    const leaving = router.push('/products/1?tab=conversions');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await leaving;
    await vi.waitFor(() => expect(plain(screen.getAllByRole('tab')[2]?.textContent)).toBe('Barcodes (3)'));
  });

  it.each(['after a refusal', 'without a save'])('W04.4, W00.7: giving up %s reads nothing again', async (when) => {
    const { user, server } = await open(1, 'Milk');
    await listed(MILK);
    const { element, dialog, code, save } = await openNew(user, 'Milk');
    await user.type(code, 'MILK-2');
    if (when === 'after a refusal') {
      await save();
      expect(await within(element).findByText('This product already has this barcode.')).toBeInTheDocument();
    }
    await settle();
    const before = server.requestsTo('GET', barcodesOf(1)).length;
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(element).not.toBeInTheDocument());
    await settle();
    expect(server.requestsTo('GET', barcodesOf(1))).toHaveLength(before);
  });

  it('D40 (e): the note follows a change of the barcodes', async () => {
    const NOTE = /cannot be converted into the stock unit “Piece”/;
    const { user } = await open(2, 'Butter', { arrange: butter });
    expect(await screen.findByText(NOTE)).toBeInTheDocument();
    await chooseAction(user, region(), '4000000000013', 'Delete');
    await answerDeletion(user, '4000000000013');
    await vi.waitFor(() => expect(screen.queryByText(NOTE)).not.toBeInTheDocument());
    const { code, amount, unit, save } = await openNew(user, 'Butter');
    await user.type(code, '4000000000013');
    await user.type(amount, '250');
    await user.selectOptions(unit, 'Gram');
    await save();
    expect(await screen.findByText(NOTE)).toBeInTheDocument();
  });

  it('W04.4, D40 (e): the reason is that of the newest product read, not of the one a form with input was loaded with', async () => {
    const { user, router, state } = await renderProduct(1, 'Milk', { arrange: ({ products, locations }) => {
      delete products[0]!.purchaseUnitId;
      products[0]!.stockUnitId = 4; // a package today: the conversion comes with the next save
      locations.units.conversions = locations.units.conversions.filter(({ scope }) => scope !== 'BARCODE');
    } });
    await user.type(screen.getByRole('textbox', { name: 'Description' }), 'x');
    await router.push('/products/1?tab=barcodes');
    await listed('None yet: It is created when the barcode is saved again');
    Object.assign(state.products[0]!, { purchaseUnitId: 2, version: state.products[0]!.version + 1 }); // by someone else
    await user.click(button('Deactivate')); // refused, and the page reads the product again
    await screen.findByText(/^The product was not changed: someone else has changed it/);
    await listed('The purchase unit “Kilogram” is a measure');
    await router.push('/products/1');
    await vi.waitFor(() => expect(screen.getByRole('textbox', { name: 'Description' })).toHaveValue('Whole milkx'));
  });

  it('W04.4, Q-SEC-7: a reader sees the barcodes and the note, but nothing to change', async () => {
    await open(2, 'Butter', { permissions: READER, arrange: butter });
    await listed('4000000000013');
    expect(await screen.findByText(/cannot be converted into the stock unit “Piece”/)).toBeInTheDocument();
    expect(screen.queryByText(/Please choose/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add barcode' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Actions for/ })).not.toBeInTheDocument();
  });

  it('W04.1, W00.7: input in the master data survives the tabs', async () => {
    const { user, router } = await renderProduct(1, 'Milk');
    await user.type(screen.getByRole('textbox', { name: 'Description' }), ' 1 l');
    await user.click(screen.getByRole('tab', { name: /^Barcodes/ }));
    await appeared('.product-barcodes tbody tr');
    await router.push('/products/1');
    await vi.waitFor(() => expect(screen.getByRole('textbox', { name: 'Description' })).toHaveValue('Whole milk 1 l'));
  });
});
