import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { fireEvent, screen, within } from '@testing-library/vue';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { settle } from '@/test/app';
import { appeared, pageHas } from '@/test/events';
import { problemResponse, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { holdAnswers, plain, sent } from '@/test/pageActions';
import { button, expectFocusOnPage, READER, renderProducts, type ProductPageOptions } from '@/test/products/productPages';
import { simulateKeys } from '@/test/products/scannerKeys';
import { completeProducts, PRODUCTS_PATH, type StoredProduct } from '@/test/products/productsServer';

/** The keys here are those of a person: as fast as a test sends them they would be a scan (W04.4). */
const keys = simulateKeys();
beforeEach(() => keys.likePerson());
const STORES_PATH = '/api/v1/stores';
const CONTRACT = resolve(process.cwd(), '../backend/openapi/openapi.json');

/**
 * W06.1: every column with the property of the contract behind it, what it shows of "Stew" (`completeProducts`), and
 * what is pasted into it and must be sent.
 */
const COLUMNS: readonly [label: string, property: string, shown: string, pasted: string, sent: unknown][] = [
  ['Name', 'name', 'Stew', 'Ragout', 'Ragout'],
  ['Product group', 'productGroupId', 'Fruit', 'Bread', 2],
  ['Parent product', 'parentProductId', 'Cheese', 'Milk', 1],
  ['Tags', 'keyIds', 'Basic supply', 'Organic', [81]],
  ['Description', 'description', 'From the pot', 'From the oven', 'From the oven'],
  ['Short text for the label', 'labelText', 'STEW', 'RAGOUT', 'RAGOUT'],
  ['Active', 'active', 'Yes', 'No', false],
  ['Track stock', 'stockTracked', 'Yes', 'Yes', undefined],
  ['Check the stock in recipes', 'checkStockInRecipes', 'No', 'Yes', true],
  ['Can be frozen', 'freezable', 'Yes', 'No', false],
  ['Kind', 'kind', 'Cooked dish', 'Food', 'FOOD'],
  ['Stock unit', 'stockUnitId', 'Kilogram', 'Gram', 1],
  ['Purchase unit', 'purchaseUnitId', 'Package', 'Piece', 8],
  ['Consume unit', 'consumeUnitId', 'Tablespoon', 'Millilitre', 3],
  ['Minimum stock', 'minStockAmount', '12.5', '21', 21],
  ['Opened packages do not count towards the minimum stock', 'openedCountsAsMissing', 'Yes', 'No', false],
  ['Quick consumption', 'quickConsumeAmount', '3.25', '22', 22],
  ['Default store', 'defaultStoreId', 'Market', 'REWE', 2],
  ['Default container type', 'defaultContainerTypeId', 'Screw jar', 'Clip jar 1 l', 1],
  ['Tare (g)', 'tareWeight', '345.5', '23', 23],
  ['Default location', 'defaultLocationId', 'Fridge', 'Pantry', 3],
  ['Consume location', 'consumeLocationId', 'Freezer', 'Fridge', 1],
  ['Move to the consume location when opened', 'moveOnOpen', 'No', 'Yes', true],
  ['Type of the due date', 'dueType', 'Use by', 'Best before', 'BEST_BEFORE'],
  ['Never expires', 'neverExpires', 'No', 'No', undefined],
  ['Days after the purchase', 'defaultDueDays', '11', '31', 31],
  ['Days after opening', 'dueDaysAfterOpen', '12', '32', 32],
  ['Days after freezing', 'dueDaysAfterFreezing', '13', '33', 33],
  ['Days after thawing', 'dueDaysAfterThawing', '14', '34', 34],
  ['To be chilled from', 'chillMode', 'Days before the due date', 'Days after the purchase', 'DAYS_AFTER_PURCHASE'],
  ['Days for chilling', 'chillDays', '5', '35', 35],
  ['Reference amount', 'nutrition.refAmount', '250', '100', 100],
  ['Unit of the reference amount', 'nutrition.refUnitId', 'Millilitre', 'Gram', 1],
  ['Energy (kcal)', 'nutrition.energyKcal', '91', '41', 41],
  ['Fat (g)', 'nutrition.fat', '9.1', '8', 8],
  ['of which saturates (g)', 'nutrition.saturatedFat', '1.2', '2', 2],
  ['Carbohydrates (g)', 'nutrition.carbohydrates', '13.4', '7', 7],
  ['of which sugars (g)', 'nutrition.sugar', '5.6', '3', 3],
  ['Fibre (g)', 'nutrition.fibre', '2.3', '4', 4],
  ['Protein (g)', 'nutrition.protein', '7.8', '6', 6],
  ['Salt (g)', 'nutrition.salt', '0.9', '1', 1],
];
/** The seven "yes or no" of a product: in three products no two of them are alike. */
const FLAGS = ['active', 'stockTracked', 'checkStockInRecipes', 'freezable', 'openedCountsAsMissing', 'moveOnOpen',
  'neverExpires'] as const;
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

/** Gouda is no child of Cheese (yet). */
const withoutChildren = ({ products }: { products: StoredProduct[] }): void => {
  delete products[3]!.parentProductId;
};

/** What Ctrl+V does in a browser. */
async function paste(text: string): Promise<void> {
  await fireEvent.paste(document.activeElement as Element, { clipboardData: { getData: () => text } });
}

async function offered(user: { click: (element: Element) => Promise<void>; keyboard: (keys: string) => Promise<void> },
  row: string, column: string): Promise<(string | null)[]> {
  await user.click(cell(row, column));
  await user.keyboard('{F2}');
  const names = within(screen.getByRole('listbox')).getAllByRole('option').map(({ textContent }) => textContent);
  await user.keyboard('{Escape}');
  return names;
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
    expect(await offered(user, 'Flour', 'Parent product')).not.toContain('Flour');
    expect(await offered(user, 'Milk', 'Parent product')).toContain('Flour');
    expect((await offered(user, 'Flour', 'Product group')).some((name) => name?.includes('(inactive)'))).toBe(true);
    expect((await offered(user, 'Milk', 'Product group')).some((name) => name?.includes('(inactive)'))).toBe(false);
  });

  it('W06.1, FM-P-7: the columns are the properties of the contract; each shows and sends its own', async () => {
    const { user, save, patches } = await renderBulk({ arrange: (state) => state.products.push(completeProducts()[0]) });
    const heads = within(screen.getByRole('grid')).getAllByRole('columnheader').slice(1).map(({ textContent }) => textContent.trim());
    expect(heads).toEqual(COLUMNS.map(([label]) => label));
    const { ProductPatchRequest, NutritionPatchRequest } = (JSON.parse(readFileSync(CONTRACT, 'utf8')) as
      { components: { schemas: Record<string, { properties: object }> } }).components.schemas;
    expect(COLUMNS.map(([, property]) => property).sort()).toEqual([
      ...Object.keys(ProductPatchRequest?.properties ?? {}).filter((name) => !['id', 'version', 'nutrition'].includes(name)),
      ...Object.keys(NutritionPatchRequest?.properties ?? {}).map((name) => `nutrition.${name}`)].sort());
    expect(COLUMNS.map(([label]) => [label, shown('Stew', label)])).toEqual(COLUMNS.map(([label, , text]) => [label, text]));

    await user.click(cell('Stew', 'Name'));
    await paste(COLUMNS.map(([, , , text]) => text).join('\t'));
    await save();
    const { products } = await sent(patches()[0]) as { products: (Record<string, unknown> & { nutrition: object })[] };
    const { id, version, nutrition, ...own } = products[0]!;
    expect([id, version, products.length]).toEqual([7, 0, 1]);
    expect({ ...own, ...Object.fromEntries(Object.entries(nutrition).map(([name, value]) => [`nutrition.${name}`, value])) })
      .toEqual(Object.fromEntries(COLUMNS.filter(([, , , , value]) => value !== undefined)
        .map(([, property, , , value]) => [property, value])));
    expect(screen.getByText('Saved products: 1')).toBeVisible();
  });

  it('W06.1: no "yes or no" column shows another one\'s value, and each switches its own', async () => {
    const rows = [1, 2, 4].map((bit, index) => ({ ...completeProducts()[1], id: 20 + index, name: `Flags ${index}`,
      chillMode: 'NONE' as const, chillDays: undefined,
      ...Object.fromEntries(FLAGS.map((flag, place) => [flag, ((place + 1) & bit) !== 0])) }));
    const { user, save, patches } = await renderBulk({ arrange: (state) => state.products.push(...rows) });
    const labels = FLAGS.map((flag) => COLUMNS.find(([, property]) => property === flag)?.[0] as string);
    expect(rows.map(({ name }) => labels.map((label) => shown(name, label) === 'Yes')))
      .toEqual(rows.map((row) => FLAGS.map((flag) => (row as unknown as Record<string, boolean>)[flag])));
    await user.click(cell('Flags 0', 'Track stock')); // or the opened packages do not count
    await user.keyboard(' ');
    for (const label of labels.filter((name) => name !== 'Track stock')) {
      await user.click(cell('Flags 0', label));
      await user.keyboard(' ');
    }
    await save();
    expect(await sent(patches()[0])).toEqual({ products: [{ id: 20, version: 0,
      ...Object.fromEntries(FLAGS.map((flag, place) => [flag, ((place + 1) & 1) === 0])) }] });
  });

  it('W06.1: the first characters of a name choose nothing: "Milk" is Milk, "g" the gram, a click takes no guess', async () => {
    const { user, enter } = await renderBulk({ arrange: (state) => {
      state.stores.groups.unshift({ ...state.stores.groups[0]!, id: 31, name: 'Milk drinks' }, { ...state.stores.groups[0]!, id: 32, name: 'Milk' });
    } });
    await enter('Flour', 'Product group', 'Milk');
    expect(shown('Flour', 'Product group')).toBe('Milk');
    await enter('Milk', 'Stock unit', 'g');
    expect(shown('Milk', 'Stock unit')).toBe('Gram');
    await user.click(cell('Flour', 'Product group'));
    await user.keyboard('Fro');
    await user.click(cell('Milk', 'Name'));
    expect(shown('Flour', 'Product group')).toBe('Milk');
  });

  it('W06.2, D35: pasted cells that depend on each other are judged by what the paste makes of the product', async () => {
    const { user } = await renderBulk();
    await user.click(cell('Salt', 'Never expires'));
    await paste('No\t5\t\t\t\tDays before the due date\t2');
    expect(['Never expires', 'Days after the purchase', 'To be chilled from', 'Days for chilling']
      .map((column) => shown('Salt', column))).toEqual(['No', '5', 'Days before the due date', '2']);
    expect(cell('Salt', 'To be chilled from')).not.toHaveAttribute('aria-invalid');
    expect(screen.getByText('Pasted cells: 7; outside the table: 0; not changeable: 0')).toBeVisible();
    await user.click(button('Undo'));
    expect(count()).toBe('Changed cells: 0, products: 0');
    expect(button('Undo')).toBeDisabled();
  });

  it('FM-P-2: the parent of other products gets none itself, and one that gets a parent is offered to no other', async () => {
    const { user, enter, save, stored } = await renderBulk();
    await user.click(cell('Cheese', 'Parent product'));
    expect(cell('Cheese', 'Parent product')).toHaveAttribute('aria-readonly', 'true');
    expect(described(cell('Cheese', 'Parent product'))).toContain('This product is the parent of other products');
    // by open changes: Flour becomes a parent, Milk gets one
    await enter('Milk', 'Parent product', 'Flour');
    expect(cell('Flour', 'Parent product')).toHaveAttribute('aria-readonly', 'true');
    expect(await offered(user, 'Salt', 'Parent product')).not.toContain('Milk');
    // the last child goes elsewhere: Cheese is free again
    await enter('Gouda', 'Parent product', 'Flour');
    expect(cell('Cheese', 'Parent product')).not.toHaveAttribute('aria-readonly');
    await enter('Cheese', 'Parent product', 'Flour');
    await save();
    expect(['Milk', 'Gouda', 'Cheese'].map((name) => stored(name).parentProductId)).toEqual([2, 2, 2]);
    expect(cell('Flour', 'Parent product'), 'also after the save').toHaveAttribute('aria-readonly', 'true');
  });

  /** Two rows below each other in the order of the names, either first. */
  const PAIRS = [['Alpha', 'Beta'], ['Beta', 'Alpha']] as const;
  const named = (names: Record<number, string>) => (state: { products: StoredProduct[] }): void => {
    state.products.forEach((product) => {
      product.name = names[product.id] ?? product.name;
    });
  };

  it.each(PAIRS)('FM-P-2, FM-P-7: a parent and its only child get another parent together, by paste and by selection (%s, %s)', async (parent, child) => {
    const { user, save, stored } = await renderBulk({ arrange: named({ 3: parent, 4: child }) });
    await user.click(cell('Alpha', 'Parent product'));
    await paste('Flour\nFlour');
    expect(screen.getByText('Pasted cells: 2; outside the table: 0; not changeable: 0')).toBeVisible();
    await user.click(button('Undo'));
    await user.click(screen.getByRole('checkbox', { name: 'Select Alpha' }));
    await user.click(screen.getByRole('checkbox', { name: 'Select Beta' }));
    await user.selectOptions(screen.getByLabelText('Field'), 'Parent product');
    await user.selectOptions(screen.getByLabelText('New value'), 'Flour');
    await user.click(button('Apply to selection'));
    expect(screen.getByText(/set in rows: 2; not possible in: 0/)).toBeVisible();
    await save();
    expect([stored(parent).parentProductId, stored(child).parentProductId]).toEqual([2, 2]);
  });

  it.each(PAIRS)('FM-P-2, FM-P-7: a product that loses its parent becomes one in the same paste (%s, %s)', async (freed, child) => {
    const { user, save, stored } = await renderBulk({ arrange: named({ 4: freed, 2: child }) });
    await user.click(cell('Alpha', 'Parent product'));
    await paste(freed === 'Alpha' ? '\nAlpha' : 'Beta\n\n');
    expect(shown(child, 'Parent product')).toBe(freed);
    expect(cell(child, 'Parent product')).not.toHaveAttribute('aria-invalid');
    await save();
    expect([stored(freed).parentProductId, stored(child).parentProductId]).toEqual([undefined, 4]);
  });

  it.each(PAIRS)('FM-P-2, FM-P-7: a parent is active or not as the same paste makes it (%s, %s)', async (parent, child) => {
    const { user, save, stored, patches } = await renderBulk({ arrange: named({ 6: parent, 2: child }) }); // inactive so far
    const lines = (active: string) => (parent === 'Alpha' ? `\t\t\t\t${active}\nAlpha\t\t\t\tYes` : `Beta\t\t\t\tYes\n\t\t\t\t${active}`);
    await user.click(cell('Alpha', 'Parent product'));
    await paste(lines('No'));
    expect(cell(child, 'Parent product')).toHaveAttribute('aria-invalid', 'true');
    await user.click(button('Undo'));
    cell('Alpha', 'Parent product').focus();
    await paste(lines('Yes'));
    expect(cell(child, 'Parent product')).not.toHaveAttribute('aria-invalid');
    await save();
    expect(stored(child).parentProductId).toBe(6);
    // and the other way: what is chosen as a parent cannot be deactivated unnoticed
    const { length } = patches();
    await user.click(cell('Salt', 'Parent product'));
    await user.keyboard('Milk{Enter}');
    await user.click(cell('Milk', 'Active'));
    await user.keyboard(' ');
    expect(cell('Salt', 'Parent product')).toHaveAttribute('aria-invalid', 'true');
    await save();
    expect(patches()).toHaveLength(length);
  });

  it('FM-P-2, W06.2: chains and circles of parents are refused in either order of the rows', async () => {
    const { user, save, patches } = await renderBulk({ arrange: (state) => {
      state.products.splice(2, 2); // Crème, Flour, Milk, Salt
    } });
    const wrong = () => ['Flour', 'Milk'].filter((name) => cell(name, 'Parent product').hasAttribute('aria-invalid'));
    for (const [text, refused] of [['Milk\nSalt', ['Flour']], ['Salt\nFlour', ['Milk']], ['Milk\nFlour', ['Flour', 'Milk']]] as const) {
      cell('Flour', 'Parent product').focus();
      await paste(text);
      expect(wrong(), text).toEqual(refused);
      await save();
      expect(patches(), text).toEqual([]);
      await user.click(button('Undo'));
      expect(count()).toBe('Changed cells: 0, products: 0');
    }
  });

  it('FM-P-2, W06.2: a pasted chain of parents is refused in its cells', async () => {
    const { user } = await renderBulk({ arrange: (state) => {
      state.products.splice(2, 2); // Crème, Flour, Milk, Salt
    } });
    await user.click(cell('Flour', 'Parent product'));
    await paste('Salt\nFlour');
    expect(shown('Flour', 'Parent product')).toBe('Salt');
    expect(cell('Milk', 'Parent product')).toHaveAttribute('aria-invalid', 'true');
    expect(shown('Milk', 'Parent product')).toBe('Flour');
  });

  it('W06.3, FM-K-4: an inactive tag can be removed from a selection, and is offered neither to add nor to replace', async () => {
    const { user } = await renderBulk({ arrange: (state) => {
      state.keys.keys.find(({ id }) => id === 82)!.active = false;
    } });
    await user.click(screen.getByRole('checkbox', { name: 'Select all rows on this page' }));
    await user.selectOptions(screen.getByLabelText('Field'), 'Tags');
    const bar = within(screen.getByRole('form', { name: 'Set a field for the selection' }));
    const boxes = () => bar.getAllByRole('checkbox', { hidden: true }).map((box) => box.closest('label')?.textContent.trim());
    expect(boxes()).toEqual(['Organic']);
    await user.selectOptions(bar.getByLabelText('Action'), 'Replace');
    expect(boxes()).toEqual(['Organic']);
    await user.selectOptions(bar.getByLabelText('Action'), 'Remove');
    expect(boxes().sort()).toEqual(['Basic supply (inactive)', 'Organic']);
    await user.click(bar.getByText('0 chosen'));
    await user.click(bar.getByLabelText('Basic supply (inactive)'));
    await user.click(button('Apply to selection'));
    expect([shown('Cheese', 'Tags'), shown('Milk', 'Tags')]).toEqual(['', 'Organic']);
    expect(boxes(), 'nobody has it any more').toEqual(['Organic']);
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
    const { enter, save, stored, state, user } = await renderBulk({ arrange: withoutChildren });
    await enter('Cheese', 'Parent product', 'Milk');
    state.products[3]!.parentProductId = 3; // Cheese becomes a parent meanwhile
    await enter('Flour', 'Name', 'MILK');
    await user.type(screen.getByLabelText('Search name'), 'gouda');
    await pageHas(() => screen.queryByRole('rowheader', { name: 'Cheese' }) === null || undefined);
    await save();
    expect(stored('Cheese').parentProductId).toBeUndefined();
    const [first] = within(problems()).getAllByRole('button');
    expect(first, 'the input stays, with its reason').toHaveTextContent('Cheese, Parent product: This product is the parent of other products');
    await user.click(first as HTMLElement);
    expect(cell('Cheese', 'Parent product')).toHaveFocus();
    await user.keyboard('{Delete}');
    await user.click(cell('MILK', 'Name'));
    await user.keyboard('Rye flour{Enter}');
    await save();
    expect(stored('Rye flour')).toMatchObject({ id: 2 });
  });

  it('FM-U-6, W06.4, D68: another stock unit is announced; the server converts the stock and the amounts not entered', async () => {
    const { enter, save, stored, state } = await renderBulk({ arrange: ({ products }) => {
      Object.assign(products[1]!, { minStockAmount: 1500, quickConsumeAmount: 250 });
      products[0]!.minStockAmount = undefined; // the content of a barcode converts entries, never amounts of the product
    } });
    expect(screen.queryByText(/^Products that get another stock unit/)).toBeNull();
    await enter('Flour', 'Stock unit', 'Kilogram');
    expect(screen.getByText(/^Products that get another stock unit: 1\. Saving converts what they still have in stock/)).toBeVisible();
    await enter('Flour', 'Quick consumption', '3');
    await enter('Milk', 'Stock unit', 'Package');
    await save();
    expect(stored('Flour')).toMatchObject({ stockUnitId: 2, minStockAmount: 1.5, quickConsumeAmount: 3 });
    expect(shown('Flour', 'Minimum stock')).toBe('1.5');
    expect(state.stock.filter(({ productId }) => productId === 1).map(({ amount }) => amount)).toEqual([2, 0.5]);
    expect(screen.queryByText(/^Products that get another stock unit/)).toBeNull();
  });

  it('FM-U-6, W06.4, D68: what stands against another stock unit is said at its cells, also in hidden columns', async () => {
    const { enter, save, stored, user } = await renderBulk({ arrange: ({ products, stock }) => {
      Object.assign(products[1]!, { minStockAmount: 1500, quickConsumeAmount: 250 });
      Object.assign(products[0]!, { stockUnitId: 4, purchaseUnitId: undefined, minStockAmount: undefined });
      stock.forEach((entry) => Object.assign(entry, { amount: 2 }));
      Object.assign(products[4]!, { stockEntries: 1 });
    } });
    await enter('Flour', 'Stock unit', 'Piece');
    await enter('Milk', 'Stock unit', 'Millilitre');
    await user.selectOptions(screen.getByLabelText('Column set'), 'General');
    await save();
    const listed = within(problems()).getAllByRole('button').map((entry) => plain(entry.textContent));
    expect(listed).toEqual([
      expect.stringMatching(/^Flour, Minimum stock: There is no conversion from Gram to Piece/),
      expect.stringMatching(/^Flour, Quick consumption: There is no conversion from Gram to Piece/),
      expect.stringMatching(/^Milk, Purchase unit: The barcodes of "Milk" say how much one Package holds\./)]);
    expect([stored('Flour').stockUnitId, stored('Milk').stockUnitId]).toEqual([1, 4]);
    await user.click(within(problems()).getAllByRole('button')[0] as HTMLElement);
    await pageHas(() => (document.activeElement === cell('Flour', 'Minimum stock') ? true : undefined));
    await user.keyboard('4{Enter}');
    await user.selectOptions(screen.getByLabelText('Column set'), FULL_SET.en);
    await enter('Flour', 'Quick consumption', '');
    await enter('Milk', 'Purchase unit', 'Package');
    await save();
    expect(stored('Flour')).toMatchObject({ stockUnitId: 8, minStockAmount: 4 });
    expect(stored('Flour').quickConsumeAmount).toBeUndefined();
    expect(stored('Milk')).toMatchObject({ stockUnitId: 3, purchaseUnitId: 4 });
  });

  it('FM-U-3, W06.4, D68: another purchase unit of a product recorded in packages is refused at its cell, in the words of the server', async () => {
    const { enter, save, stored } = await renderBulk({ arrange: ({ recordedPackages }) => {
      recordedPackages.push({ barcodeId: 11, unitId: 4 });
    } });
    await enter('Milk', 'Purchase unit', 'Piece');
    await save();
    expect(within(problems()).getAllByRole('button').map((entry) => plain(entry.textContent))).toEqual([
      expect.stringMatching(/^Milk, Purchase unit: Stock, bookings or prices of "Milk" are recorded in Package/)]);
    expect(stored('Milk').purchaseUnitId).toBe(4);
  });

  it('FM-U-6, D68: stock without a way into the unit, and an amount too small to be stored, refuse it at the stock unit', async () => {
    const { enter, save, stored } = await renderBulk({ arrange: ({ products, stock }) => {
      Object.assign(products[1]!, { stockEntries: 1 });
      stock.push({ id: 60, productId: 2, amount: 0.01, locationId: 1 });
    } });
    await enter('Milk', 'Stock unit', 'Piece');
    await enter('Milk', 'Minimum stock', '5');
    await enter('Flour', 'Stock unit', 'Kilogram');
    await save();
    expect(within(problems()).getAllByRole('button').map((entry) => plain(entry.textContent))).toEqual([
      expect.stringMatching(/^Milk, Stock unit: "Milk" has stock or bookings in Millilitre, and there is no conversion from Millilitre to Piece/),
      expect.stringMatching(/^Flour, Stock unit: An amount of "Flour" or its price would be too small or too large/)]);
    expect(stored('Flour').stockUnitId).toBe(1);
    await expectFocusOnPage();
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
    // saving again would overwrite: asked first, and what was said stays
    await save();
    expect(await question()).toHaveTextContent('Cells in which saving replaces or empties a value that someone else has saved in the meantime: 1');
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    await settle();
    expect(stored('Milk').tareWeight).toBe(9);
    await user.click(within(problems()).getByRole('button', { name: /^Take the other value/ }));
    await save();
    expect(stored('Milk')).toMatchObject({ version: 5, tareWeight: 9, quickConsumeAmount: 7, labelText: 'Theirs' });
    expect(stored('Flour').tareWeight).toBe(6);
  });

  it('W06.4: a value someone else changed is overwritten once the user says so', async () => {
    const { enter, save, stored, state, user } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    Object.assign(state.products[0]!, { version: 4, tareWeight: 9 });
    await save();
    await save();
    await user.click(within(await question()).getByRole('button', { name: 'Overwrite and save' }));
    await settle();
    expect(stored('Milk')).toMatchObject({ version: 5, tareWeight: 5 });
  });

  it('W06.4: an undo, another value, a paste or a field set for the selection never drop the question, which counts cells', async () => {
    const { save, stored, state, user, patches } = await renderBulk();
    const intoTare = async (text: string): Promise<void> => {
      cell('Milk', 'Tare (g)').focus(); // a second click would edit it
      await paste(text);
    };
    await intoTare('61');
    await intoTare('62');
    await user.click(cell('Milk', 'Quick consumption'));
    await paste('7');
    Object.assign(state.products[0]!, { version: 4, tareWeight: 99, quickConsumeAmount: 98 });
    await save();
    const decline = async (): Promise<void> => {
      const sentBefore = patches().length;
      await save();
      expect(await question()).toHaveTextContent('someone else has saved in the meantime: 2'); // cells of one product
      await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
      await settle();
      expect(patches()).toHaveLength(sentBefore);
      expect(stored('Milk')).toMatchObject({ version: 4, tareWeight: 99, quickConsumeAmount: 98 });
      expect(within(problems()).getByRole('button', { name: 'Milk, Tare (g): Someone else has changed this value to: 99' })).toBeVisible();
    };
    await intoTare('63');
    await decline();
    await user.click(button('Undo')); // the paste of 63
    expect(shown('Milk', 'Tare (g)')).toBe('62');
    await decline();
    await user.click(cell('Milk', 'Tare (g)'));
    await user.keyboard('64{Enter}');
    await decline();
    await user.click(screen.getByRole('checkbox', { name: 'Select Milk' }));
    await user.selectOptions(screen.getByLabelText('Field'), 'Tare (g)');
    await user.type(screen.getByLabelText('New value'), '65{Enter}');
    await decline();
    await save();
    await user.click(within(await question()).getByRole('button', { name: 'Overwrite and save' }));
    await settle();
    expect(stored('Milk')).toMatchObject({ version: 5, tareWeight: 65, quickConsumeAmount: 7 });
  });

  it.each([
    { rule: 'never expires, against days', change: ['Never expires', 'Yes'], theirs: { defaultDueDays: 5, dueDaysAfterOpen: 2 },
      listed: [/^Flour, Days after the purchase: This product never expires.*Someone else has changed this value to: 5$/,
        /^Flour, Days after opening: This product never expires.*Someone else has changed this value to: 2$/] },
    { rule: 'no stock tracking, against the minimum stock', change: ['Track stock', 'No'], theirs: { minStockAmount: 3 },
      listed: [/^Flour, Minimum stock: The stock of this product is not tracked.*Someone else has changed this value to: 3$/] },
    { rule: 'no chilling, against the days for it', change: ['To be chilled from', 'No'], theirs: { chillDays: 8 },
      listed: [/^Flour, Days for chilling: .*Someone else has changed this value to: 8$/] },
  ])('W06.4, D35: a value someone else saved is not emptied by a change of the user without a question ($rule)', async ({ change, theirs, listed }) => {
    const { save, stored, state, user, patches } = await renderBulk({ arrange: ({ products }) =>
      Object.assign(products[1]!, { defaultDueDays: undefined, chillMode: 'DAYS_AFTER_PURCHASE', chillDays: 4 }) });
    await user.click(cell('Flour', change[0]!));
    await paste(change[1]!);
    await user.selectOptions(screen.getByLabelText('Column set'), 'General'); // the cells it empties are hidden
    Object.assign(state.products[1]!, { version: 4, ...theirs });
    await save();
    for (const name of listed) {
      expect(within(problems()).getByRole('button', { name })).toBeVisible();
    }
    expect(within(problems()).getAllByRole('button'), 'no value to take: the rule stands against it').toHaveLength(listed.length);
    const { length } = patches();
    await save();
    expect(await question()).toHaveTextContent(`saved in the meantime: ${listed.length}`);
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    await settle();
    expect(patches()).toHaveLength(length);
    expect(stored('Flour')).toMatchObject(theirs);
    await save();
    await user.click(within(await question()).getByRole('button', { name: 'Overwrite and save' }));
    await settle();
    expect(Object.keys(theirs).map((field) => stored('Flour')[field as keyof StoredProduct])).toEqual(listed.map(() => undefined));
  });

  it.each([
    { rule: 'days, against never expires', entered: ['Days after the purchase', '5'], theirs: { neverExpires: true, defaultDueDays: undefined },
      listed: 'Flour, Days after the purchase: Your entry can no longer apply: 5. Someone else has changed “Never expires” to: Yes. This product never expires.',
      back: ['Never expires', 'No'], sentBack: { neverExpires: false, defaultDueDays: 5 } },
    { rule: 'minimum stock, against no stock tracking', entered: ['Minimum stock', '3.5'], theirs: { stockTracked: false, minStockAmount: undefined },
      listed: 'Flour, Minimum stock: Your entry can no longer apply: 3.5. Someone else has changed “Track stock” to: No. The stock of this product is not tracked.',
      back: ['Track stock', 'Yes'], sentBack: { stockTracked: true, minStockAmount: 3.5 } },
    { rule: 'days for chilling, against no chilling', entered: ['Days for chilling', '9'], theirs: { chillMode: 'NONE', chillDays: undefined },
      listed: 'Flour, Days for chilling: Your entry can no longer apply: 9. Someone else has changed “To be chilled from” to: No.',
      back: ['To be chilled from', 'Days after the purchase'], sentBack: { chillMode: 'DAYS_AFTER_PURCHASE', chillDays: 9 } },
  ])('W06.4, D35: an entry someone else rules out is named, also in a hidden column, and never sent ($rule)', async ({ entered, theirs, listed, back, sentBack }) => {
    const { save, stored, state, user, patches, enter } = await renderBulk({ arrange: ({ products }) =>
      Object.assign(products[1]!, { chillMode: 'DAYS_AFTER_PURCHASE', chillDays: 4 }) });
    await enter('Flour', entered[0]!, entered[1]!);
    await enter('Flour', 'Tare (g)', '7');
    await user.selectOptions(screen.getByLabelText('Column set'), 'General'); // the cell is hidden
    Object.assign(state.products[1]!, { version: 4, ...theirs });
    await save();
    expect(problems()).toHaveTextContent('Nothing was saved. Your other changes are still in the table.');
    expect(problems()).toHaveTextContent('Entries of yours that can no longer apply, because someone else has saved a value that rules them out: 1.');
    expect(problems()).toHaveTextContent('Cells to check: 1');
    expect(within(problems()).getAllByRole('button')[0]).toHaveTextContent(listed);
    expect(count()).toBe('Changed cells: 1, products: 1');
    await save();
    const { products } = await sent(patches().at(-1)) as { products: object[] };
    expect(products.map((product) => Object.keys(product))).toEqual([['id', 'version', 'tareWeight']]);
    expect(stored('Flour')).toMatchObject({ version: 5, tareWeight: 7, ...theirs });
    // still named after the save, until it is dismissed or possible again
    const named = () => screen.queryByRole('region', { name: /^Entries of yours that can no longer apply/ });
    expect(named()).toHaveTextContent(listed);
    await user.click(within(named()!).getByRole('button', { name: new RegExp(`^Flour, ${entered[0]}`) }));
    expect(cell('Flour', entered[0]!)).toHaveFocus();
    expect(described(cell('Flour', entered[0]!))).toContain('Your entry can no longer apply');
    await user.selectOptions(screen.getByLabelText('Column set'), FULL_SET.en);
    cell('Flour', back[0]!).focus();
    await paste(back[1]!);
    expect(named()).toBeNull();
    await user.click(button('Undo'));
    await user.click(within(named()!).getByRole('button', { name: `Dismiss: Flour, ${entered[0]}` }));
    await settle();
    expect(named()).toBeNull();
    expect(document.body).not.toHaveFocus();
    await user.click(button('Undo'));
    cell('Flour', back[0]!).focus();
    await paste(back[1]!);
    await save();
    expect(stored('Flour')).toMatchObject({ version: 6, ...sentBack });
  });

  it('W06.4, W00.7: leaving asks and "Discard changes" works while only an entry someone else rules out is left', async () => {
    const { save, state, user, enter } = await renderBulk();
    await enter('Flour', 'Minimum stock', '3.5');
    Object.assign(state.products[1]!, { version: 4, stockTracked: false, minStockAmount: undefined });
    await save();
    expect(count()).toBe('Changed cells: 0, products: 0');
    expect(button('Save')).toBeDisabled();
    await user.click(button('Back to the products'));
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    expect(problems()).toHaveTextContent('Your entry can no longer apply: 3.5.');
    await user.click(button('Discard changes'));
    await user.click(within(await question()).getByRole('button', { name: 'Discard changes' }));
    await settle();
    expect(screen.queryByText(/Your entry can no longer apply/)).toBeNull();
  });

  /** Someone else saves the tare of Milk. */
  const saveTheirs = (state: { products: StoredProduct[] }, tareWeight: number): void => {
    const [milk] = state.products;
    Object.assign(milk!, { version: milk!.version + 1, tareWeight });
  };
  const reload = async (user: { click: (element: Element) => Promise<void> }): Promise<void> => {
    await user.click(within(within(screen.getByRole('grid')).getAllByRole('columnheader')[1] as HTMLElement).getByRole('button'));
    await settle();
  };
  const answerQuestion = async (user: { click: (element: Element) => Promise<void> }, name: string): Promise<void> => {
    await user.click(within(await question()).getByRole('button', { name }));
    await settle();
  };

  it('W06.4: a value seen before it was changed needs no question; one saved since then does, though it was there before', async () => {
    const { enter, save, stored, state, user } = await renderBulk({ arrange: ({ products }) => {
      products[0]!.tareWeight = 10;
    } });
    await enter('Milk', 'Tare (g)', '20');
    await user.click(button('Undo'));
    saveTheirs(state, 30);
    await reload(user);
    expect(shown('Milk', 'Tare (g)')).toBe('30');
    await enter('Milk', 'Tare (g)', '40');
    saveTheirs(state, 10);
    await save(); // no question about the 30, which was seen; the server refuses
    expect(problems()).toHaveTextContent('Milk, Tare (g): Someone else has changed this value to: 10');
    await save();
    expect(await question()).toHaveTextContent('saved in the meantime: 1');
    await answerQuestion(user, 'Keep editing');
    expect(stored('Milk').tareWeight).toBe(10);
    await save();
    await answerQuestion(user, 'Overwrite and save');
    expect(stored('Milk').tareWeight).toBe(40);
  });

  it('W06.4: the same after their value was taken; a value that is theirs again as it was is asked about, too (D43 f)', async () => {
    const { enter, save, stored, state, user } = await renderBulk({ arrange: ({ products }) => {
      products[0]!.tareWeight = 10;
    } });
    await enter('Milk', 'Tare (g)', '20');
    saveTheirs(state, 30);
    await save();
    await user.click(within(problems()).getByRole('button', { name: /^Take the other value/ }));
    await enter('Milk', 'Tare (g)', '40');
    saveTheirs(state, 10);
    await save();
    await save();
    await answerQuestion(user, 'Overwrite and save');
    expect(stored('Milk').tareWeight).toBe(40);
    // made against 40: theirs 50, then 40 again
    await enter('Milk', 'Tare (g)', '45');
    saveTheirs(state, 50);
    await save();
    saveTheirs(state, 40);
    await save();
    await answerQuestion(user, 'Overwrite and save'); // about the 50; the server refuses
    await save();
    expect(await question()).toHaveTextContent('saved in the meantime: 1');
    expect(stored('Milk').tareWeight).toBe(40);
    await answerQuestion(user, 'Overwrite and save');
    expect(stored('Milk').tareWeight).toBe(45);
  });

  it.each([{ reaction: 'overwrites it', own: 20 }, { reaction: 'goes on editing', own: 25 }])(
    'W06.4, D43 f, D48: a value set back to what it was at first is never replaced without the question (the user $reaction)',
    async ({ own }) => {
      const { enter, save, stored, state, user, patches } = await renderBulk({ arrange: ({ products }) => {
        products[0]!.tareWeight = 10;
      } });
      await enter('Milk', 'Tare (g)', '20');
      saveTheirs(state, 30);
      await save(); // refused: the 30 is read
      await save();
      expect(await question()).toHaveTextContent('saved in the meantime: 1');
      if (own === 25) {
        await answerQuestion(user, 'Keep editing');
        await enter('Milk', 'Tare (g)', '25');
        await save();
      }
      saveTheirs(state, 10); // while the question about the 30 is open
      await answerQuestion(user, 'Overwrite and save');
      expect(stored('Milk').tareWeight).toBe(10);
      expect(problems()).toHaveTextContent('Milk, Tare (g): Someone else has changed this value to: 10');
      const sentBefore = patches().length;
      await save();
      expect(await question()).toHaveTextContent('saved in the meantime: 1');
      expect(patches()).toHaveLength(sentBefore);
      expect(stored('Milk').tareWeight).toBe(10);
      await answerQuestion(user, 'Overwrite and save');
      expect(stored('Milk').tareWeight).toBe(own);
    });

  const holding = async (held: ReturnType<typeof holdAnswers>, user: { click: (element: Element) => Promise<void>; keyboard: (keys: string) => Promise<void> }) => {
    await user.click(cell('Milk', 'Tare (g)'));
    await user.keyboard('4');
    held.open();
    await settle();
    await user.keyboard('0{Enter}');
  };

  it('W06.4: products read again after a lost answer never replace what an open editor was opened on', async () => {
    const { enter, save, server, stored, state, user } = await renderBulk({ arrange: ({ products }) => {
      products[0]!.tareWeight = 10;
    } });
    await enter('Milk', 'Description', 'New');
    server.on('PATCH', PRODUCTS_PATH, () => {
      saveTheirs(state, 30);
      return new Response('', { status: 502 });
    });
    const held = holdAnswers('GET', `${PRODUCTS_PATH}/1`);
    server.on('GET', `${PRODUCTS_PATH}/1`, server.handlerFor('GET', `${PRODUCTS_PATH}/1`));
    held.before(server);
    await save();
    await holding(held, user);
    await save();
    expect(await question()).toHaveTextContent('that someone else has saved in the meantime: 1. Cells in which it replaces or empties a value of which it is not known who saved it, because the answer to an earlier save was lost: 1');
    expect(await question()).toHaveTextContent('Overwrite the changes of others?');
    expect(screen.getByText(/^Cells of yours in which someone else has saved another value/)).toHaveTextContent('in the meantime: 1.');
    await answerQuestion(user, 'Keep editing');
    expect(stored('Milk').tareWeight).toBe(30);
  });

  it('W06.4: the answer to a search never replaces what an open editor was opened on', async () => {
    const { save, server, stored, state, user } = await renderBulk({ arrange: ({ products }) => {
      products[0]!.tareWeight = 10;
    } });
    saveTheirs(state, 30);
    const held = holdAnswers('GET', PRODUCTS_PATH);
    held.before(server);
    await fireEvent.update(screen.getByLabelText('Search name'), 'Milk');
    await vi.waitFor(() => expect(server.requestsTo('GET', PRODUCTS_PATH).at(-1)?.url).toContain('q=Milk'));
    await holding(held, user);
    await save();
    await answerQuestion(user, 'Keep editing');
    expect(stored('Milk').tareWeight).toBe(30);
    // an editor left as it was opened enters nothing
    await user.click(within(screen.getByRole('region', { name: /^Cells of yours/ })).getByRole('button', { name: /^Take the other value/ }));
    await settle();
    expect([shown('Milk', 'Tare (g)'), count()]).toEqual(['30', 'Changed cells: 0, products: 0']);
  });

  it.each([
    { action: 'typing', act: (user: { keyboard: (keys: string) => Promise<void> }) => user.keyboard('40{Enter}'), stores: 40 },
    { action: 'Delete', act: (user: { keyboard: (keys: string) => Promise<void> }) => user.keyboard('{Delete}'), stores: undefined },
    { action: 'a paste', act: () => paste('40'), stores: 40 },
  ])('W06.1, W06.4: input goes to the product that has the focus, though others arrived above it ($action)', async ({ act, stores }) => {
    const { save, server, stored, user, patches } = await renderBulk({ arrange: ({ products }) => {
      products.forEach((product) => Object.assign(product, { tareWeight: 10 }));
    } });
    await fireEvent.update(screen.getByLabelText('Search name'), 'Milk');
    await pageHas(() => (screen.queryAllByRole('rowheader').length === 1 ? true : undefined));
    const held = holdAnswers('GET', PRODUCTS_PATH);
    held.before(server);
    await fireEvent.update(screen.getByLabelText('Search name'), '');
    await vi.waitFor(() => expect(server.requestsTo('GET', PRODUCTS_PATH).at(-1)?.url).not.toContain('q='));
    await user.click(cell('Milk', 'Tare (g)'));
    held.open();
    await settle();
    expect(screen.getAllByRole('rowheader').findIndex(({ textContent }) => textContent.trim() === 'Milk')).toBeGreaterThan(0);
    await act(user);
    await save();
    expect((await sent(patches().at(-1)) as { products: { id: number }[] }).products.map(({ id }) => id)).toEqual([stored('Milk').id]);
    expect(stored('Milk').tareWeight).toBe(stores);
  });

  it('Q-UX-1: a table that cannot be read again gives the focus of its cell to the table as a whole', async () => {
    const { server, user } = await renderBulk();
    server.on('GET', PRODUCTS_PATH, () => new Response('', { status: 503 }));
    await fireEvent.update(screen.getByLabelText('Search name'), 'Milk');
    await user.click(cell('Milk', 'Tare (g)'));
    await pageHas(() => (screen.queryAllByRole('rowheader').length === 0 ? true : undefined));
    await settle();
    expect(document.activeElement).toHaveAttribute('data-focus-home');
  });

  it('Q-UX-1, W06.4: a table that cannot be read again keeps the focus, and says what was typed and not entered', async () => {
    const { server, user } = await renderBulk();
    await user.click(cell('Milk', 'Tare (g)'));
    await user.keyboard('4');
    server.on('GET', PRODUCTS_PATH, () => new Response('', { status: 503 }));
    await fireEvent.update(screen.getByLabelText('Search name'), 'Milk');
    expect(await pageHas(() => screen.queryByText(/^Your entry was not taken over/) ?? undefined)).toHaveTextContent('Milk, Tare (g): 4');
    await settle();
    expect(count()).toBe('Changed cells: 0, products: 0');
    expect(document.body).not.toHaveFocus();
  });

  it('W06.4: an editor left as it was opened enters nothing, though the cell was changed by someone else meanwhile', async () => {
    const { server, state, user } = await renderBulk({ arrange: ({ products }) => {
      products[0]!.tareWeight = 10;
    } });
    saveTheirs(state, 30);
    const held = holdAnswers('GET', PRODUCTS_PATH);
    held.before(server);
    await fireEvent.update(screen.getByLabelText('Search name'), 'Milk');
    await user.click(cell('Milk', 'Tare (g)'));
    await user.keyboard('{F2}');
    await vi.waitFor(() => expect(server.requestsTo('GET', PRODUCTS_PATH).at(-1)?.url).toContain('q=Milk'));
    held.open();
    await settle();
    await user.keyboard('{Enter}');
    expect([shown('Milk', 'Tare (g)'), count()]).toEqual(['30', 'Changed cells: 0, products: 0']);
  });

  it.each([{ read: 'at once' }, { read: 'only after the next save' }])('W06.4: after a lost answer a value that is as it was before is asked about: it may be someone\'s decision (read $read)', async ({ read }) => {
    const { enter, save, server, stored, state, user } = await renderBulk({ arrange: ({ products }) => {
      products[0]!.tareWeight = 10;
    } });
    await enter('Milk', 'Tare (g)', '20');
    const answer = server.handlerFor('PATCH', PRODUCTS_PATH);
    server.on('PATCH', PRODUCTS_PATH, async (request) => {
      await answer(request);
      saveTheirs(state, 10);
      server.on('PATCH', PRODUCTS_PATH, answer);
      return new Response('', { status: 502 });
    });
    const one = `${PRODUCTS_PATH}/1`;
    const readOne = server.handlerFor('GET', one);
    if (read !== 'at once') {
      server.on('GET', one, () => new Response('', { status: 502 }));
    }
    await save();
    if (read !== 'at once') {
      server.on('GET', one, readOne);
      await save(); // refused: the version sent is an old one
    }
    expect(stored('Milk').version).toBe(2);
    expect(screen.getByRole('button', { name: 'Milk, Tare (g): The answer to your save was lost. The value is now: 10' })).toBeVisible();
    cell('Milk', 'Tare (g)').focus();
    await settle();
    expect(described(cell('Milk', 'Tare (g)'))).toContain('The answer to your save was lost. The value is now: 10');
    expect(screen.getByText(/^Cells of yours whose save got no answer/)).toHaveTextContent('another value: 1.');
    expect(screen.queryByText(/someone else has (changed this|saved another) value/i)).toBeNull();
    await save();
    expect(await question()).toHaveTextContent('Replace the values that are saved now?');
    expect(await question()).toHaveTextContent('it is not known who saved the values that are there now. Cells in which saving replaces or empties such a value: 1');
    await answerQuestion(user, 'Keep editing');
    expect(stored('Milk').tareWeight).toBe(10);
  });

  /** The next save is stored but gets no answer, nor does the reading after it. */
  const loseSave = (server: FakeServer, id = 1): void => {
    const [answer, one] = [server.handlerFor('PATCH', PRODUCTS_PATH), `${PRODUCTS_PATH}/${id}`];
    const readOne = server.handlerFor('GET', one);
    server.on('GET', one, () => new Response('', { status: 502 }));
    server.on('PATCH', PRODUCTS_PATH, async (request) => {
      await answer(request);
      server.on('PATCH', PRODUCTS_PATH, (next) => {
        server.on('GET', one, readOne);
        return answer(next);
      });
      return new Response('', { status: 502 });
    });
  };
  const LOST = {
    en: { conflict: 'The answer to an earlier save of yours was lost, so it is not known who has changed products since: 1. The table now shows',
      cell: 'Milk, Tare (g): The answer to your save was lost. The value is now: 20', others: /someone else/i,
      entry: 'The answer to your save was lost. “Never expires” is now: Yes.',
      ruledOut: 'Entries of yours that can no longer apply, because a value that is saved now rules them out: 1.' },
    de: { conflict: 'Die Antwort auf ein früheres Speichern von Ihnen ging verloren; deshalb ist nicht bekannt, wer seitdem Lebensmittel geändert hat: 1. Die Tabelle zeigt jetzt',
      cell: 'Milk, Tara (g): Die Antwort auf Ihr Speichern ging verloren. Der Wert ist jetzt: 20', others: /jemand anderes/i,
      entry: 'Die Antwort auf Ihr Speichern ging verloren. „Läuft nicht ab“ ist jetzt: Ja.',
      ruledOut: 'Eingaben von Ihnen, die nicht mehr möglich sind, weil ein jetzt gespeicherter Wert sie ausschließt: 1.' },
  };

  it.each(['en', 'de'] as const)('W06.4, D48: a conflict with the user\'s own save that got no answer is not blamed on others (%s)', async (language) => {
    const { enter, save, server, stored } = await renderBulk({ german: language === 'de' });
    const tare = language === 'de' ? 'Tara (g)' : 'Tare (g)';
    await enter('Milk', tare, '20');
    loseSave(server);
    await save();
    await enter('Milk', tare, '30');
    await save();
    expect(problems()).toHaveTextContent(LOST[language].conflict);
    expect(screen.getByRole('button', { name: LOST[language].cell })).toBeVisible();
    expect(screen.queryByText(LOST[language].others)).toBeNull();
    expect(stored('Milk').tareWeight).toBe(20);
  });

  /** Discards the input; the list is not read again. */
  async function discardAll(user: Awaited<ReturnType<typeof renderBulk>>['user'], label = 'Discard changes'): Promise<void> {
    await user.click(button(label));
    await answerQuestion(user, label);
  }

  it.each(['en', 'de'] as const)('W06.4, D48: nor is it after the changes were discarded (%s)', async (language) => {
    const german = language === 'de';
    const { enter, save, server, stored, user } = await renderBulk({ german });
    const tare = german ? 'Tara (g)' : 'Tare (g)';
    await enter('Milk', tare, '20');
    loseSave(server);
    await save();
    await discardAll(user, german ? 'Änderungen verwerfen' : 'Discard changes');
    await enter('Milk', tare, '30');
    await save();
    expect(problems()).toHaveTextContent(LOST[language].conflict);
    expect(screen.getByRole('button', { name: LOST[language].cell })).toBeVisible();
    await save();
    expect(await question()).toHaveTextContent(german ? 'Jetzt gespeicherte Werte ersetzen?' : 'Replace the values that are saved now?');
    expect(screen.queryByText(LOST[language].others)).toBeNull();
    expect(stored('Milk').tareWeight).toBe(20);
  });

  it('W06.4, D48: a value of someone else is theirs also after the changes were discarded', async () => {
    const { enter, save, server, state, user } = await renderBulk();
    await enter('Milk', 'Tare (g)', '20');
    loseSave(server);
    await save();
    await discardAll(user);
    await enter('Milk', 'Tare (g)', '30');
    Object.assign(state.products[0]!, { version: 9, tareWeight: 50 });
    await save();
    expect(problems()).toHaveTextContent('Someone else has changed or deleted products in the meantime: 1.');
    expect(problems()).not.toHaveTextContent(/your save was lost|save of yours was lost/);
    await save();
    expect(await question()).toHaveTextContent('Overwrite the changes of others?');
  });

  it('W06.4, D48: a conflict with an own save without an answer that replaces nothing speaks of nobody else', async () => {
    const { enter, save, server } = await renderBulk();
    await enter('Milk', 'Tare (g)', '20');
    loseSave(server);
    await save();
    await enter('Milk', 'Days after the purchase', '5');
    await save();
    expect(problems()).toHaveTextContent('None of your changes replaces another value now. Save again to keep them.');
    expect(problems()).not.toHaveTextContent('of theirs');
  });

  it('W06.4, D48: beside it, what others have changed is still called theirs', async () => {
    const { enter, save, server, state } = await renderBulk();
    await enter('Milk', 'Tare (g)', '20');
    loseSave(server);
    await save();
    await enter('Milk', 'Tare (g)', '30');
    await enter('Flour', 'Tare (g)', '6');
    Object.assign(state.products[1]!, { version: 4, tareWeight: 9 });
    await save();
    expect(problems()).toHaveTextContent('Someone else has changed or deleted products in the meantime: 1.');
    expect(problems()).toHaveTextContent(LOST.en.conflict);
  });

  it('W06.4, D48: nor while the current state cannot be read either', async () => {
    const { enter, save, server } = await renderBulk();
    await enter('Milk', 'Tare (g)', '20');
    loseSave(server);
    await save();
    await enter('Milk', 'Tare (g)', '30');
    const answer = server.handlerFor('PATCH', PRODUCTS_PATH);
    server.on('PATCH', PRODUCTS_PATH, async (request) => {
      const answered = await answer(request);
      server.on('GET', `${PRODUCTS_PATH}/1`, () => new Response('', { status: 502 }));
      return answered;
    });
    await save();
    expect(problems()).toHaveTextContent('it is not known who has changed products since: 1. Their current state could not be read.');
    expect(screen.queryByText(/someone else/i)).toBeNull();
  });

  it.each(['en', 'de'] as const)('W06.4, D48, D35: input ruled out by the user\'s own save without an answer is not blamed on others (%s)', async (language) => {
    const german = language === 'de';
    const { save, server, user } = await renderBulk({ german, arrange: ({ products }) =>
      Object.assign(products[1]!, { neverExpires: false, defaultDueDays: undefined }) });
    await user.click(cell('Flour', german ? 'Läuft nicht ab' : 'Never expires'));
    await paste(german ? 'Ja' : 'Yes');
    loseSave(server, 2);
    await save();
    await user.click(button(german ? 'Rückgängig' : 'Undo'));
    await user.click(cell('Flour', german ? 'Tage ab Einkauf' : 'Days after the purchase'));
    await paste('5');
    await save();
    expect(problems()).toHaveTextContent(LOST[language].entry);
    expect(problems()).toHaveTextContent(LOST[language].ruledOut);
    expect(screen.queryByText(LOST[language].others)).toBeNull();
  });

  it('W06.4: a value both users entered is done: it is not sent again when the other one changes it back', async () => {
    const { enter, save, stored, state } = await renderBulk({ arrange: ({ products }) => {
      products[0]!.tareWeight = 10;
    } });
    await enter('Milk', 'Tare (g)', '20');
    await enter('Milk', 'Description', 'New');
    saveTheirs(state, 20);
    await save();
    expect(count()).toBe('Changed cells: 1, products: 1');
    // nothing of theirs is replaced: the page says so instead of naming cells there are none of
    expect(problems()).toHaveTextContent('None of your changes replaces a value of theirs now. Save again to keep yours.');
    expect(problems()).not.toHaveTextContent('listed here');
    saveTheirs(state, 10);
    await save();
    await save();
    expect(stored('Milk')).toMatchObject({ tareWeight: 10, description: 'New' });
  });

  it('W06.4: what the question is about is listed above the table, also when no save was refused', async () => {
    const { enter, save, server, state, user } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    server.on('PATCH', PRODUCTS_PATH, () => { // lost, and someone else was faster
      saveTheirs(state, 9);
      return new Response('', { status: 502 });
    });
    await save();
    const listed = await pageHas(() => screen.queryByRole('region', { name: /^Cells of yours in which someone else has saved another value in the meantime: 1\./ }) ?? undefined);
    expect(within(listed).getByRole('button', { name: 'Milk, Tare (g): Someone else has changed this value to: 9' })).toBeVisible();
    await save();
    await answerQuestion(user, 'Keep editing');
    await user.click(within(listed).getByRole('button', { name: /^Take the other value/ }));
    await settle();
    expect(screen.queryByRole('region', { name: /^Cells of yours/ })).toBeNull();
    expect(document.body).not.toHaveFocus();
  });

  it.each([
    { rule: 'days before the due date, against never expires', entered: ['To be chilled from', 'Days before the due date'],
      theirs: { neverExpires: true, defaultDueDays: undefined }, listed: 'Flour, To be chilled from: Someone else has changed “Never expires” to: Yes. A product that never expires' },
    { rule: 'never expires, against days before the due date', entered: ['Never expires', 'Yes'],
      theirs: { chillMode: 'DAYS_BEFORE_DUE' }, listed: 'Flour, To be chilled from: Someone else has changed “To be chilled from” to: Days before the due date. A product that never expires' },
  ])('W06.4, D35: a cell the rules refuse because of what someone else saved says so ($rule)', async ({ entered, theirs, listed }) => {
    const { save, state, user } = await renderBulk({ arrange: ({ products }) =>
      Object.assign(products[1]!, { chillMode: 'DAYS_AFTER_PURCHASE', chillDays: 4, defaultDueDays: undefined }) });
    await user.click(cell('Flour', entered[0]!));
    await paste(entered[1]!);
    Object.assign(state.products[1]!, { version: 4, ...theirs });
    await save();
    expect(within(problems()).getAllByRole('button')[0]).toHaveTextContent(listed);
    await user.click(within(problems()).getAllByRole('button')[0]!);
    expect(described(cell('Flour', 'To be chilled from'))).toContain('Someone else has changed');
  });

  it('W06.4: the other reasons of a refusal stay while the current state is read again', async () => {
    const { enter, save, server, user } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    const answer = server.handlerFor('GET', `${PRODUCTS_PATH}/1`);
    server.on('GET', `${PRODUCTS_PATH}/1`, () => new Response('', { status: 502 }));
    server.on('PATCH', PRODUCTS_PATH, () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed.', { errors: [
      { field: 'products[0].version', code: 'CONCURRENT_MODIFICATION', message: 'Changed.' },
      { field: 'products', code: 'OTHER', message: 'Something else is wrong as well.' }] }));
    await save();
    for (const read of [false, true]) {
      expect(problems()).toHaveTextContent('Something else is wrong as well.');
      if (read) {
        server.on('GET', `${PRODUCTS_PATH}/1`, answer);
      }
      await user.click(within(problems()).getByRole('button', { name: 'Try again' }));
      await settle();
    }
    expect(problems()).not.toHaveTextContent('could not be read');
    expect(problems()).toHaveTextContent('Something else is wrong as well.');
  });

  it('W06.2, FM-P-2: an inactive parent is known by its record: pasted by its name, or as it was called while inactive', async () => {
    const { user, save, stored } = await renderBulk({ arrange: ({ products }) => {
      Object.assign(products[2]!, { active: false }); // Cheese, the parent of Gouda
    } });
    expect(shown('Gouda', 'Parent product')).toBe('Cheese (inactive)');
    await user.click(cell('Gouda', 'Parent product'));
    await paste('Cheese');
    expect([shown('Gouda', 'Parent product'), count()]).toEqual(['Cheese (inactive)', 'Changed cells: 0, products: 0']);
    // in the order of the names: Cheese, Crème, Flour; Crème is activated by the same paste
    await user.click(cell('Crème', 'Parent product'));
    await paste('\t\t\t\tYes\nCrème (inactive)\t\t\t\tYes');
    expect(cell('Flour', 'Parent product')).not.toHaveAttribute('aria-invalid');
    expect(shown('Flour', 'Parent product')).toBe('Crème');
    await save();
    expect([stored('Crème').active, stored('Flour').parentProductId]).toEqual([true, 6]);
    cell('Flour', 'Parent product').focus();
    await user.keyboard('{F2}{Control>}a{/Control}inactive');
    expect(within(screen.getByRole('listbox')).queryAllByRole('option'), 'no other name is searched').toEqual([]);
  });

  it('W06.4: when the current state cannot be read after a conflict, the page says that nothing was saved, and reads again', async () => {
    const { enter, save, state, server, user } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    Object.assign(state.products[0]!, { version: 4, tareWeight: 9 });
    let broken = true;
    const answer = server.handlerFor('GET', `${PRODUCTS_PATH}/1`);
    server.on('GET', `${PRODUCTS_PATH}/1`, (request) => (broken ? problemResponse(500, 'INTERNAL_ERROR', 'Broken') : answer(request)));
    await save();
    expect(problems()).toHaveTextContent('Someone else has changed or deleted products in the meantime: 1. Their current state could not be read.');
    expect(count()).toBe('Changed cells: 1, products: 1');
    await user.click(within(problems()).getByRole('button', { name: 'Try again' }));
    await settle();
    expect(problems()).toHaveTextContent('could not be read');
    broken = false;
    await user.click(within(problems()).getByRole('button', { name: 'Try again' }));
    await settle();
    expect(problems()).not.toHaveTextContent('could not be read');
    expect(within(problems()).getByRole('button', { name: 'Milk, Tare (g): Someone else has changed this value to: 9' })).toBeVisible();
    expect(shown('Milk', 'Tare (g)')).toBe('5');
    expect(document.body).not.toHaveFocus();
  });

  it('W06.4: a conflict without the products it means: all that were sent are read again', async () => {
    const { enter, save, server, state } = await renderBulk();
    await enter('Milk', 'Tare (g)', '5');
    await enter('Flour', 'Tare (g)', '6');
    Object.assign(state.products[1]!, { version: 4, tareWeight: 9 });
    server.on('PATCH', PRODUCTS_PATH, () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile'));
    await save();
    expect(problems()).toHaveTextContent('Someone else has changed or deleted products in the meantime: 2.');
    expect(within(problems()).getByRole('button', { name: 'Flour, Tare (g): Someone else has changed this value to: 9' })).toBeVisible();
  });

  it('W06.4: more than ten products are read again through the list, whatever filter it has', async () => {
    const many = Array.from({ length: 530 }, (_, index) => ({ ...completeProducts()[1], id: 1000 + index, name: `Of many ${index}` }));
    const { user, save, state, server } = await renderBulk({ arrange: ({ products }) => products.push(...many), all: false });
    await user.type(screen.getByLabelText('Search name'), 'of many 52');
    await pageHas(() => screen.queryByRole('rowheader', { name: 'Milk' }) === null || undefined);
    await user.click(screen.getByRole('checkbox', { name: 'Select all rows on this page' }));
    await user.selectOptions(screen.getByLabelText('Field'), 'Tare (g)');
    await user.type(screen.getByLabelText('New value'), '5{Enter}');
    expect(count()).toBe('Changed cells: 11, products: 11'); // 52 and 520 to 529
    many.slice(520).forEach(({ id }) => Object.assign(state.products.find((product) => product.id === id)!, { version: 3, tareWeight: 9 }));
    state.products.splice(state.products.findIndex(({ id }) => id === 1052), 1);
    const before = server.requestsTo('GET', PRODUCTS_PATH).length;
    await save();
    expect(problems()).toHaveTextContent('Someone else has changed or deleted products in the meantime: 11.');
    expect(within(problems()).getAllByRole('button', { name: 'Drop its changes' })).toHaveLength(1);
    expect(within(problems()).getAllByRole('button', { name: /^Take the other value/ })).toHaveLength(10);
    const queries = server.requestsTo('GET', PRODUCTS_PATH).slice(before).map(({ url }) => new URL(url).searchParams);
    expect(queries.filter((query) => query.get('sort') === 'id,asc').map((query) => query.get('q')))
      .toEqual([null, null]); // both pages, without the search
    const single = many.filter(({ id }) => server.requestsTo('GET', `${PRODUCTS_PATH}/${id}`).length > 0);
    expect(single.map(({ id }) => id), 'only one the list does not have').toEqual([1052]);
  });

  it('W06.1, W06.4: the choices are read again when the server refuses one, the parents also after a save', async () => {
    const { enter, save, state, server, user } = await renderBulk();
    const reads = (path: string, topLevel = false) => server.requestsTo('GET', path)
      .filter(({ url }) => !topLevel || new URL(url).searchParams.has('topLevel')).length;
    await enter('Milk', 'Default store', 'Market');
    state.stores.stores.find(({ name }) => name === 'Market')!.active = false;
    const stores = reads(STORES_PATH);
    await save();
    expect(reads(STORES_PATH)).toBe(stores + 1);
    expect((await offered(user, 'Flour', 'Default store'))).not.toContain('Market');
    await user.click(cell('Milk', 'Default store'));
    await user.keyboard('REWE{Enter}');
    await enter('Milk', 'Name', 'Oat milk');
    const parents = reads(PRODUCTS_PATH, true);
    await save();
    expect(reads(PRODUCTS_PATH, true)).toBe(parents + 1);
    expect(await offered(user, 'Flour', 'Parent product')).toContain('Oat milk');
  });

  it('W06.4, W00.7: an open editor counts as a change: Back asks, and "Keep editing" returns to its cell', async () => {
    const { user, router } = await renderBulk();
    await router.push('/products');
    await router.push('/products/bulk');
    // The list of products left behind names 'Milk' too: wait for what only the bulk page has.
    const columnSet = await pageHas(() => screen.queryByLabelText('Column set') ?? undefined);
    await pageHas(() => screen.queryByRole('rowheader', { name: 'Milk' }) ?? undefined);
    await user.selectOptions(columnSet, FULL_SET.en);
    await user.click(cell('Milk', 'Tare (g)'));
    await user.keyboard('5');
    router.back();
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    await settle();
    expect(router.currentRoute.value.path).toBe('/products/bulk');
    expect(shown('Milk', 'Tare (g)')).toBe('5');
    expect(cell('Milk', 'Tare (g)')).toHaveFocus();
  });

  it('W06.4, W00.7: closing the tab asks while only an editor is open', async () => {
    const { user } = await renderBulk();
    const asks = () => !window.dispatchEvent(new Event('beforeunload', { cancelable: true }));
    expect(asks()).toBe(false);
    await user.click(cell('Milk', 'Tare (g)'));
    await user.keyboard('5');
    await settle();
    expect(asks()).toBe(true);
    await user.keyboard('{Escape}');
    await settle();
    expect(asks()).toBe(false);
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
    // it was the user's own save: nobody else is said to have changed the value
    await enter('Milk', 'Tare (g)', '6');
    cell('Milk', 'Tare (g)').focus();
    await settle();
    expect(described(cell('Milk', 'Tare (g)'))).toContain('Changed, before: 5');
    expect(described(cell('Milk', 'Tare (g)'))).not.toContain('Someone else');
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

  /** 502 products on two pages, each with a new text for its label. */
  async function renderMany() {
    const many = Array.from({ length: 501 }, (_, index) => ({ ...completeProducts()[0], id: 1000 + index, keyIds: [], parentProductId: undefined,
      name: `Of many ${String(index).padStart(3, '0')}` }));
    const app = await renderBulk({ arrange: (state) => {
      state.products.push(...many);
      state.products.splice(1, 5);
    }, before: (server) => {
      server.views.set('products.bulk', { version: 1, content: { size: 500, columns: {
        productGroupId: false, parentProductId: false, keyIds: false, description: false, active: false,
        stockTracked: false, checkStockInRecipes: false, freezable: false } } });
    }, all: false });
    const { user } = app;
    const selectAll = async () => {
      await user.click(screen.getByRole('checkbox', { name: 'Select all rows on this page' }));
      await user.click(button('Apply to selection'));
    };
    await user.selectOptions(screen.getByLabelText('Field'), 'Short text for the label');
    await fireEvent.update(screen.getByLabelText('New value'), 'New');
    await selectAll();
    await user.click(button('Next page'));
    await settle();
    await selectAll();
    expect(count()).toBe('Changed cells: 502, products: 502');
    return app;
  }

  it('FM-P-7, W06.4: after a lost answer to the first step, the question about the next first step names what is not known', async () => {
    const { user, server, state } = await renderMany();
    server.on('PATCH', PRODUCTS_PATH, () => {
      Object.assign(state.products[0]!, { version: 9, description: 'Theirs' });
      return new Response('', { status: 502 });
    });
    await user.click(button('Save'));
    await user.click(within(await question()).getByRole('button', { name: 'Save the first part' }));
    await pageHas(() => screen.queryByText(/^Cells of yours whose save got no answer/) ?? undefined);
    await user.click(button('Save'));
    expect(await question()).toHaveTextContent('about the first one only: products 500 of 502.');
    expect(await question()).toHaveTextContent('in the meantime: 0. Cells in this step in which it is not known who saved the value, because the answer to an earlier save was lost: 1 (both together in all steps: 1)');
  }, 60_000);

  it('W06.3, W04.4: a scan into a cell is not used and said; an open editor keeps what the user typed, a cell without one stays', async () => {
    const { user, save, stored } = await renderBulk();
    await user.click(cell('Milk', 'Short text for the label'));
    await user.keyboard('MI');
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    keys.likePerson();
    await pageHas(() => screen.queryByText('The scanned code was not used: nothing is scanned here at the moment.') ?? undefined);
    expect(within(cell('Milk', 'Short text for the label')).getByRole('textbox')).toHaveValue('MI');
    await user.keyboard('LK{Enter}');
    await user.click(cell('Cheese', 'Default store'));
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    keys.likePerson();
    await settle();
    expect(within(cell('Cheese', 'Default store')).queryByRole('combobox')).toBeNull();
    expect(cell('Cheese', 'Default store')).toHaveFocus();
    const store = stored('Cheese').defaultStoreId;
    await save();
    expect(stored('Milk').labelText).toBe('MILK');
    expect(stored('Cheese').defaultStoreId).toBe(store);
  });

  it('FM-P-7: more than 500 changed products are never split without asking', async () => {
    const { user, patches, state } = await renderMany();
    await user.click(button('Save'));
    expect(await question()).toHaveTextContent('so it takes several steps');
    expect(await question()).toHaveTextContent('If a later step is refused, the earlier ones stay saved.');
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    expect(patches()).toHaveLength(0);
    await user.click(button('Save'));
    // someone else has changed two of them, one in each step
    [state.products[0]!, state.products.at(-1)!].forEach((product) => Object.assign(product, { version: 9, labelText: 'Theirs' }));
    await user.click(within(await question()).getByRole('button', { name: 'Save the first part' }));
    await pageHas(() => screen.queryByRole('region', { name: /Nothing was saved/ }) ?? undefined);
    await user.click(button('Save'));
    expect(await question()).toHaveTextContent('about the first one only: products 500 of 502. Cells in this step');
    expect(await question()).toHaveTextContent('in the meantime: 1 (of 1 in all steps)');
    await user.click(within(await question()).getByRole('button', { name: 'Overwrite and save' }));
    await user.click(within(await question()).getByRole('button', { name: 'Save the first part' }));
    expect(await pageHas(() => screen.queryByText('Products with changes that are still open: 2') ?? undefined)).toBeVisible();
    expect((await sent(patches().at(-1)) as { products: unknown[] }).products).toHaveLength(500);
  }, 60_000);

  it('Q-I18N-3, W06.2: decimals in German; messages follow a language switch', async () => {
    const { enter, save, stored, user, server } = await renderBulk({ german: true });
    await enter('Milk', 'Tara (g)', '1,5');
    await enter('Cheese', 'Name', 'MILK');
    await save();
    expect(stored('Milk').tareWeight).toBeUndefined();
    await switchLanguage(server, user, 'English');
    expect(within(problems()).getByRole('button', { name: 'MILK, Name: Please check this entry and save again.' }))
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
