import { fireEvent, screen, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { settle } from '@/test/app';
import { appeared, pageHas } from '@/test/events';
import { problemResponse } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { holdAnswers, plain, sent } from '@/test/pageActions';
import { button, READER, renderProducts, type ProductPageOptions } from '@/test/products/productPages';
import { completeProducts, PRODUCTS_PATH, type StoredProduct } from '@/test/products/productsServer';

const STORES_PATH = '/api/v1/stores';
const FULL_SET = { en: 'All fields', de: 'Alle Felder' };

async function renderBulk(options: ProductPageOptions & { all?: boolean } = {}) {
  const app = await renderProducts('/products/bulk', options);
  await pageHas(() => screen.queryByRole('rowheader', { name: 'Milk' }) ?? undefined);
  if (options.all !== false) {
    const german = options.german === true;
    await app.user.selectOptions(screen.getByLabelText(german ? 'Spaltenauswahl' : 'Column set'),
      german ? FULL_SET.de : FULL_SET.en);
  }
  const stored = (name: string) => app.state.products.find((product) => product.name === name) as StoredProduct;
  return { ...app, stored, patches: () => app.server.requestsTo('PATCH', PRODUCTS_PATH),
    /** Types into a cell. */
    enter: async (name: string, column: string, text: string) => {
      await app.user.click(cell(name, column));
      await app.user.keyboard(text === '' ? '{Delete}' : `${text}{Enter}`);
    },
    save: async () => {
      await app.user.click(button(options.german === true ? 'Speichern' : 'Save'));
      await settle();
    } };
}

function columnIndex(name: string): number {
  const index = within(screen.getByRole('grid')).getAllByRole('columnheader')
    .findIndex((head) => head.textContent.trim() === name);
  expect(index, `column ${name}`).toBeGreaterThan(0);
  return index;
}

function cell(row: string, column: string): HTMLElement {
  const line = screen.getByRole('rowheader', { name: row }).closest('tr') as HTMLTableRowElement;
  return line.cells[columnIndex(column)] as HTMLElement;
}

const shown = (row: string, column: string) => plain(cell(row, column).textContent).trim();
const described = (element: Element) => document.getElementById(element.getAttribute('aria-describedby') ?? '')?.textContent ?? '';
const count = () => screen.getByText(/^Changed cells: /).textContent.trim();
const question = async () => await appeared('[role="alertdialog"]') as HTMLElement;
const problems = () => screen.getByRole('region', { name: /Nothing was saved|Es wurde nichts gespeichert/ });

describe('bulk editing of products (W06, FM-P-7)', () => {
  it('W06.1: reached from the list of products by those who may change them; a reader sees no table', async () => {
    const { user, router } = await renderProducts('/products');
    await user.click(await pageHas(() => screen.queryByRole('button', { name: 'Edit many' }) ?? undefined));
    expect(await pageHas(() => screen.queryByRole('heading', { level: 1, name: 'Edit many products' }) ?? undefined)).toBeVisible();
    expect(router.currentRoute.value.path).toBe('/products/bulk');
    await user.click(button('Back to the products'));
    expect(await pageHas(() => screen.queryByRole('heading', { level: 1, name: 'Products' }) ?? undefined)).toBeVisible();
  });

  it('W06.1: without the permission to change, neither the way nor the page', async () => {
    await renderProducts('/products', { permissions: READER });
    expect(screen.queryByRole('button', { name: 'Edit many' })).toBeNull();
  });

  it('W06.1: without the permission to change, the address shows no table', async () => {
    await renderProducts('/products/bulk', { permissions: READER });
    expect(screen.queryByRole('grid')).toBeNull();
  });

  it('W06.1, W04.2: every field of the master data has a cell; the first set shows the general ones', async () => {
    const { user } = await renderBulk({ all: false });
    const heads = () => within(screen.getByRole('grid')).getAllByRole('columnheader').slice(1)
      .map(({ textContent }) => textContent.trim());
    expect(heads()).toEqual(['Name', 'Product group', 'Parent product', 'Tags', 'Description', 'Short text for the label',
      'Active', 'Track stock', 'Check the stock in recipes', 'Can be frozen']);
    expect(screen.getByLabelText('Column set')).toHaveDisplayValue('General');
    await user.selectOptions(screen.getByLabelText('Column set'), 'Nutrition');
    expect(heads()).toHaveLength(11);
    await user.selectOptions(screen.getByLabelText('Column set'), 'All fields');
    expect(heads()).toHaveLength(41);
    expect(screen.getByLabelText('Column set')).toHaveDisplayValue('All fields');
    expect(screen.queryByRole('button', { name: 'Save as set' })).toBeNull();
    expect([shown('Milk', 'Product group'), shown('Milk', 'Stock unit'), shown('Milk', 'Fat (g)'), shown('Milk', 'Track stock')])
      .toEqual(['Frozen', 'Millilitre', '3.5', 'Yes']);
  });

  it('W06.4, FM-P-7: only what was changed is sent, each kind as the API takes it; null clears', async () => {
    const [stew] = completeProducts();
    const { enter, save, patches, stored, user } = await renderBulk({ arrange: (state) => state.products.push(stew) });
    await enter('Stew', 'Description', '');
    await enter('Stew', 'Short text for the label', 'Pot ');
    await enter('Stew', 'Default store', '');
    await enter('Stew', 'Consume unit', 'gram');
    await enter('Stew', 'Tare (g)', '1.25');
    await enter('Stew', 'Fat (g)', '');
    await enter('Stew', 'Salt (g)', '0.5');
    await enter('Stew', 'Type of the due date', 'best');
    await user.click(cell('Stew', 'Tags'));
    await user.keyboard('{F2} {Enter}');
    await user.click(cell('Stew', 'Can be frozen'));
    await user.keyboard(' ');
    expect(count()).toBe('Changed cells: 10, products: 1');
    await save();
    const { products } = await sent(patches()[0]) as { products: Record<string, unknown>[] };
    expect(products).toEqual([{ id: 7, version: 0, description: null, labelText: 'Pot', defaultStoreId: null,
      consumeUnitId: 1, tareWeight: 1.25, dueType: 'BEST_BEFORE', freezable: false,
      keyIds: expect.arrayContaining([81, 82]) as unknown, nutrition: { fat: null, salt: 0.5 } }]);
    expect(stored('Stew')).toMatchObject({ version: 1, labelText: 'Pot', nutrition: { salt: 0.5, sugar: 5.6 } });
    expect(screen.getByText('Saved products: 1')).toBeVisible();
    expect(count()).toBe('Changed cells: 0, products: 0');
    await enter('Stew', 'Tare (g)', '2');
    await save();
    expect(await sent(patches()[1])).toEqual({ products: [{ id: 7, version: 1, tareWeight: 2 }] });
  });

  it('D35, FM-CH-1, FM-P-1: what a change rules out is emptied and saved with it, never offered', async () => {
    const { user, save, stored, patches } = await renderBulk();
    await user.click(cell('Milk', 'Never expires'));
    await user.keyboard(' ');
    expect(shown('Milk', 'Days after the purchase')).toBe('');
    await user.click(cell('Milk', 'Days after opening'));
    expect(described(cell('Milk', 'Days after opening'))).toContain('This product never expires.');
    await user.click(cell('Milk', 'To be chilled from'));
    expect(described(cell('Milk', 'To be chilled from'))).toContain('has no due date to count from');
    await user.keyboard('{F2}');
    expect(screen.getAllByRole('option', { name: /./ }).filter((option) => option.closest('ul') !== null)
      .map(({ textContent }) => textContent)).not.toContain('Days before the due date');
    await user.keyboard('{Home}{ArrowUp}{ArrowUp}{ArrowUp}{Enter}');
    expect(shown('Milk', 'Days for chilling')).toBe('');
    await user.click(cell('Milk', 'Track stock'));
    await user.keyboard(' ');
    expect(shown('Milk', 'Minimum stock')).toBe('');
    await save();
    expect(patches()).toHaveLength(1);
    expect(stored('Milk')).toMatchObject({ neverExpires: true, chillMode: 'NONE', stockTracked: false });
    expect(stored('Milk').minStockAmount ?? stored('Milk').defaultDueDays ?? stored('Milk').chillDays).toBeUndefined();
  });

  it('FM-P-2, FM-P-1: a product is not its own parent; an inactive record is offered only where it is used', async () => {
    const { user } = await renderBulk({ arrange: (state) => {
      state.stores.groups.find(({ id }) => id === 2)!.active = false;
    } });
    const offered = async (row: string, column: string) => {
      await user.click(cell(row, column));
      await user.keyboard('{F2}');
      const names = within(screen.getByRole('listbox')).getAllByRole('option').map(({ textContent }) => textContent);
      await user.keyboard('{Escape}');
      return names;
    };
    expect(await offered('Flour', 'Parent product')).not.toContain('Flour');
    expect(await offered('Milk', 'Parent product')).toContain('Flour');
    expect((await offered('Flour', 'Product group')).some((name) => name?.includes('(inactive)'))).toBe(true);
    expect((await offered('Milk', 'Product group')).some((name) => name?.includes('(inactive)'))).toBe(false);
  });

  it('W06.4: the rules of the product\'s page hold in the cells; saving leads to them without a request', async () => {
    const { enter, save, patches, user } = await renderBulk();
    await enter('Milk', 'Name', ' ');
    await user.click(cell('Milk', 'Name'));
    await user.keyboard('{F2}{Control>}a{/Control}{Backspace}{Enter}');
    await enter('Flour', 'Minimum stock', '1.23456');
    await enter('Flour', 'Short text for the label', 'x'.repeat(101));
    await user.click(cell('Flour', 'Stock unit'));
    await user.keyboard('Barrel{Enter}');
    await save();
    expect(patches()).toHaveLength(0);
    expect(document.activeElement).toHaveTextContent('Nothing was saved. Your changes are still in the table.');
    expect(within(problems()).getAllByRole('button').map(({ textContent }) => textContent)).toEqual([
      'Milk, Name: Please fill in this field.',
      'Flour, Short text for the label: At most 100 characters are allowed.',
      'Flour, Stock unit: “Barrel” is not among the choices.',
      'Flour, Minimum stock: At most 4 decimal places are allowed.']);
  });

  it('W06.4: the three stages of the server: nothing is saved, each error at its cell, the next stage after the correction', async () => {
    const { enter, save, stored, user, server } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    server.on('PATCH', PRODUCTS_PATH, () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid', { errors: [
      { field: 'products[0].tareWeight', code: 'INVALID', message: 'The value is invalid.' },
      { field: 'products', code: 'SIZE', message: 'Too many' }] }));
    await save();
    expect(problems()).toHaveTextContent('Too many');
    expect(problems()).toHaveTextContent('The server checks in several steps.');
    await user.click(button('Milk, Tare (g): The value is invalid.'));
    expect(cell('Milk', 'Tare (g)')).toHaveFocus();
    expect(cell('Milk', 'Tare (g)')).toHaveAttribute('aria-invalid', 'true');
    expect(stored('Milk').tareWeight).toBeUndefined();
  });

  it('W06.4, FM-P-2: the rules between products come from the server, also for a row that is filtered away', async () => {
    const { enter, save, stored, user } = await renderBulk();
    await enter('Cheese', 'Parent product', 'Milk');
    await enter('Flour', 'Name', 'MILK');
    await user.type(screen.getByLabelText('Search name'), 'gouda');
    await pageHas(() => screen.queryByRole('rowheader', { name: 'Cheese' }) === null || undefined);
    await save();
    expect(stored('Cheese').parentProductId).toBeUndefined();
    const [first] = within(problems()).getAllByRole('button');
    expect(first).toHaveTextContent('Cheese, Parent product:');
    await user.click(first as HTMLElement);
    expect(cell('Cheese', 'Parent product')).toHaveFocus();
    await user.keyboard('{Delete}');
    await user.click(cell('MILK', 'Name'));
    await user.keyboard('Rye flour{Enter}');
    await save();
    expect(stored('Rye flour')).toMatchObject({ id: 2 });
  });

  it('W06.4: someone else changed a product: the input stays on top, their other values are shown, saving again overwrites', async () => {
    const { enter, save, stored, state, user } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    await enter('Milk', 'Quick consumption', '7');
    await enter('Flour', 'Tare (g)', '6');
    Object.assign(state.products[0]!, { version: 4, tareWeight: 9, labelText: 'Theirs' });
    await save();
    expect(stored('Flour').tareWeight).toBeUndefined();
    expect(problems()).toHaveTextContent('Someone else has changed or deleted products in the meantime: 1.');
    expect(shown('Milk', 'Short text for the label')).toBe('Theirs');
    expect([shown('Milk', 'Tare (g)'), shown('Milk', 'Quick consumption')]).toEqual(['5', '7']);
    expect(within(problems()).getAllByRole('button').map(({ textContent }) => textContent.trim()))
      .toEqual(['Milk, Tare (g): Someone else has changed this value to: 9', 'Take the other value']);
    await user.click(within(problems()).getByRole('button', { name: /^Take the other value/ }));
    await save();
    expect(stored('Milk')).toMatchObject({ version: 5, tareWeight: 9, quickConsumeAmount: 7, labelText: 'Theirs' });
    expect(stored('Flour').tareWeight).toBe(6);
  });

  it('W06.4: a product someone else deleted cannot be saved; its changes are dropped, the others go on', async () => {
    const { enter, save, stored, state, user } = await renderBulk();
    await enter('Crème', 'Tare (g)', '5');
    await enter('Flour', 'Tare (g)', '6');
    state.products.splice(5, 1);
    await save();
    expect(within(problems()).getByRole('button', { name: /^Crème: Someone else has deleted this entry/ })).toBeVisible();
    await user.click(within(problems()).getByRole('button', { name: 'Drop its changes' }));
    await save();
    expect(stored('Flour').tareWeight).toBe(6);
  });

  it('W06.4: after a lost answer the products are read again; what was saved is no open change any more', async () => {
    const { enter, server, state, stored, user } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    server.on('PATCH', PRODUCTS_PATH, () => {
      Object.assign(state.products[0]!, { version: 1, tareWeight: 5 });
      return new Response('', { status: 502 });
    });
    await user.click(button('Save'));
    await pageHas(() => count() === 'Changed cells: 0, products: 0' || undefined);
    expect(shown('Milk', 'Tare (g)')).toBe('5');
    expect(stored('Milk').version).toBe(1);
  });

  it('FM-NU-4: implausible nutrition values are saved; the hint names the product and leads to it', async () => {
    const { enter, save, stored, user } = await renderBulk();
    await enter('Milk', 'of which saturates (g)', '9');
    await enter('Flour', 'Tare (g)', '3');
    await save();
    expect(stored('Milk').nutrition?.saturatedFat).toBe(9);
    expect(screen.getByText(/The saved values look implausible/)).toBeVisible();
    await user.click(button('Milk'));
    expect(cell('Milk', 'Energy (kcal)')).toHaveFocus();
    await user.click(button('Close message'));
    expect(screen.queryByText(/The saved values look implausible/)).toBeNull();
  });

  it('W06.4: discard asks and restores the loaded state; leaving asks as well', async () => {
    const { enter, user, router } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    await user.click(button('Discard changes'));
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    expect(count()).toBe('Changed cells: 1, products: 1');
    await user.click(button('Back to the products'));
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    expect(router.currentRoute.value.path).toBe('/products/bulk');
    await user.click(button('Show changed only'));
    expect(screen.queryByRole('rowheader', { name: 'Flour' })).toBeNull();
    await user.click(button('Undo'));
    expect(shown('Milk', 'Tare (g)')).toBe('');
    await user.keyboard('5{Enter}');
    await user.click(button('Discard changes'));
    await user.click(within(await question()).getByRole('button', { name: 'Discard changes' }));
    await settle();
    expect(count()).toBe('Changed cells: 0, products: 0');
    expect(screen.getByRole('rowheader', { name: 'Flour' })).toBeVisible();
    expect(document.body).not.toHaveFocus();
  });

  it('W06.4: while a save runs no cell can be changed and leaving waits for it', async () => {
    const { enter, user, server, router } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    const held = holdAnswers('PATCH', PRODUCTS_PATH);
    held.before(server);
    await user.click(button('Save'));
    await user.click(cell('Flour', 'Tare (g)'));
    await user.keyboard('7');
    expect(screen.queryByRole('textbox', { name: 'Tare (g), Flour' })).toBeNull();
    await user.click(button('Back to the products'));
    held.open();
    expect(await pageHas(() => screen.queryByRole('heading', { level: 1, name: 'Products' }) ?? undefined)).toBeVisible();
    expect(router.currentRoute.value.path).toBe('/products');
  });

  it('FM-P-7: more than 500 changed products are never split without asking', async () => {
    const many = Array.from({ length: 501 }, (_, index) => ({ ...completeProducts()[0], id: 1000 + index, keyIds: [], parentProductId: undefined,
      name: `Of many ${String(index).padStart(3, '0')}` }));
    const { user, patches } = await renderBulk({ arrange: (state) => {
      state.products.push(...many);
      state.products.splice(1, 5);
    }, before: (server) => {
      server.views.set('products.bulk', { version: 1, content: { size: 500, columns: {
        productGroupId: false, parentProductId: false, keyIds: false, description: false, active: false,
        stockTracked: false, checkStockInRecipes: false, freezable: false } } });
    }, all: false });
    const selectAll = async () => {
      await user.click(screen.getByRole('checkbox', { name: 'Select all rows' }));
      await user.click(button('Apply to selection'));
    };
    await user.selectOptions(screen.getByLabelText('Field'), 'Short text for the label');
    await fireEvent.update(screen.getByLabelText('New value'), 'New');
    await selectAll();
    await user.click(button('Next page'));
    await settle();
    await selectAll();
    expect(count()).toBe('Changed cells: 502, products: 502');
    await user.click(button('Save'));
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    expect(patches()).toHaveLength(0);
    await user.click(button('Save'));
    await user.click(within(await question()).getByRole('button', { name: 'Save the first part' }));
    expect(await pageHas(() => screen.queryByText('Products with changes that are still open: 2') ?? undefined)).toBeVisible();
    expect((await sent(patches()[0]) as { products: unknown[] }).products).toHaveLength(500);
  }, 60_000);

  it('Q-I18N-3, W06.2: decimals in German; messages follow a language switch', async () => {
    const { enter, save, stored, user, server } = await renderBulk({ german: true });
    await enter('Milk', 'Tara (g)', '1,5');
    await enter('Cheese', 'Übergeordnetes Lebensmittel', 'Milk');
    await save();
    expect(stored('Milk').tareWeight).toBeUndefined();
    await switchLanguage(server, user, 'English');
    expect(within(problems()).getByRole('button', { name: 'Cheese, Parent product: Please check this entry and save again.' }))
      .toBeVisible();
    expect(shown('Milk', 'Tare (g)')).toBe('1.5');
  });

  it('W00.7: choices that cannot be loaded are said once and can be read again', async () => {
    let broken = true;
    const { user } = await renderProducts('/products/bulk', { before: (server) => {
      const answer = server.handlerFor('GET', STORES_PATH);
      server.on('GET', STORES_PATH, (request) => (broken ? problemResponse(500, 'INTERNAL_ERROR', 'Broken') : answer(request)));
    } });
    expect(await pageHas(() => screen.queryByText('The choices for “Default store” could not be loaded.') ?? undefined)).toBeVisible();
    broken = false;
    await user.click(button('Try again'));
    await pageHas(() => screen.queryByText(/could not be loaded/) === null || undefined);
  });
});
