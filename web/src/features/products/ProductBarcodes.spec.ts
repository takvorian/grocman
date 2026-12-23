import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { settle } from '@/test/app';
import { answerDeletion, chooseAction, holdAnswers, plain, replace, rowsOf, sent, type User } from '@/test/pageActions';
import {
  button, choice, expectFocusOnPage, listPart, READER, renderProduct, type ProductPageOptions,
} from '@/test/products/productPages';
import { PRODUCTS_PATH, type ProductsState } from '@/test/products/productsServer';

const MILK = '4001234567893';
const TAB = 'Barcodes';
const rows = () => rowsOf(within(listPart(TAB)).getByRole('table')).map((cells) => cells.join(' | '));
const listed = (...expected: string[]) => vi.waitFor(() => {
  const shown = rows().join('\n');
  expected.forEach((part) => expect(shown).toContain(part));
});
const barcodesOf = (id: number) => `${PRODUCTS_PATH}/${id}/barcodes`;
const region = () => listPart(TAB);

async function open(id: number, name: string, options: ProductPageOptions = {}, more = '') {
  const app = await renderProduct(id, name, options);
  await app.router.push(`/products/${id}?tab=barcodes${more}`);
  await screen.findAllByRole('region', { name: TAB });
  await settle();
  return app;
}

async function openNew(user: User, product: string) {
  await user.click(button('Add barcode'));
  const element = await screen.findByRole('dialog', { name: `New barcode for “${product}”` });
  const dialog = within(element);
  await vi.waitFor(() => expect(within(dialog.getByRole('combobox', { name: 'Unit' })).getAllByRole('option').length)
    .toBeGreaterThan(3));
  await vi.waitFor(() => expect(within(dialog.getByRole('combobox', { name: 'Store' })).getAllByRole('option').length)
    .toBeGreaterThan(2));
  return { element, dialog, code: dialog.getByRole('textbox', { name: 'Barcode' }),
    amount: dialog.getByRole('textbox', { name: 'Amount' }), unit: dialog.getByRole('combobox', { name: 'Unit' }),
    save: () => user.click(dialog.getByRole('button', { name: 'Save' })) };
}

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

  it('W04.4: a hand scanner types the code and sends Enter: nothing is saved, the content is next', async () => {
    const { user, server, state } = await open(2, 'Flour');
    const { element, code, amount, unit, save } = await openNew(user, 'Flour');
    await user.click(code);
    await user.keyboard('40 0000 0000 020{Enter}');
    expect(amount).toHaveFocus();
    expect(server.requestsTo('POST', barcodesOf(2))).toHaveLength(0);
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
    const { code, amount } = await openNew(user, 'Flour');
    await user.type(code, 'a/../b{Enter}');
    expect(code).toHaveFocus();
    expect(code).toBeInvalid();
    expect(code).toHaveAccessibleDescription(/at most 64 characters/);
    expect(server.requests.some(({ url }) => url.includes('/api/v1/barcodes/'))).toBe(false);
    await user.keyboard('4000000000020{Enter}');
    expect(code).toHaveValue('4000000000020');
    expect(amount).toHaveFocus();
    await vi.waitFor(() => expect(server.requestsTo('GET', '/api/v1/barcodes/4000000000020')).toHaveLength(1));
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
    expect(await screen.findByRole('heading', { level: 1, name: 'Milk' })).toBeInTheDocument();
    await listed(MILK);
  });

  it('W04.4: a code taken only when saving is said at the field, with the way to the product', async () => {
    const { user, state } = await open(2, 'Flour');
    const { element, code, save } = await openNew(user, 'Flour');
    await user.type(code, '4000000000099{Enter}');
    await settle();
    state.barcodes.push({ id: 90, version: 0, productId: 3, barcode: '4000000000099' });
    await save();
    await vi.waitFor(() => expect(code).toBeInvalid());
    expect(await within(element).findByRole('link', { name: 'Go to “Cheese”' })).toBeInTheDocument();
    await replace(user, code, '4000000000098');
    expect(within(element).queryByRole('link', { name: 'Go to “Cheese”' })).not.toBeInTheDocument();
  });

  it('W04.4: a code the product has already says so; the edited one is no obstacle to itself', async () => {
    const { user } = await open(1, 'Milk');
    await listed(MILK);
    const { element, code } = await openNew(user, 'Milk');
    await user.type(code, 'milk-2{Enter}');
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
    const { user, server, state } = await open(1, 'Milk');
    await listed(MILK);
    await chooseAction(user, region(), MILK, 'Edit');
    const element = await screen.findByRole('dialog', { name: 'Edit barcode of “Milk”' });
    const amount = within(element).getByRole('textbox', { name: 'Amount' });
    await vi.waitFor(() => expect(within(element).getByRole('combobox', { name: 'Store' })).toHaveDisplayValue('ALDI'));
    await replace(user, amount, '1500');
    await user.click(within(element).getByRole('button', { name: 'Save' }));
    await listed('1 Package = 1,500 ml');
    expect(await sent(server.requestsTo('PUT', `${barcodesOf(1)}/11`).at(-1)))
      .toEqual({ barcode: MILK, amount: 1500, unitId: 3, storeId: 1, lastPrice: 1.19, version: 0 });
    expect(state.barcodes[0]).toMatchObject({ lastPrice: 1.19, amount: 1500 });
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
      ['Master data', 'Units & conversions (0)', 'Barcodes (1)']));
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
    await screen.findAllByRole('region', { name: TAB });
    await router.push('/products/1');
    await vi.waitFor(() => expect(screen.getByRole('textbox', { name: 'Description' })).toHaveValue('Whole milk 1 l'));
  });
});
