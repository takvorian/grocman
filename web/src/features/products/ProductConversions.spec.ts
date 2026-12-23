import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { settle } from '@/test/app';
import { answerDeletion, chooseAction, holdAnswers, plain, replace, rowsOf, sent, type User } from '@/test/pageActions';
import {
  button, choice, expectFocusOnPage, listPart, optionsOf, READER, renderProduct, section, text, type ProductPageOptions,
} from '@/test/products/productPages';
import { CONVERSIONS_PATH } from '@/test/units/unitsServer';

const OWN = 'Conversions of this product';
const GLOBAL = 'Global conversions';
const TEST = 'Test a conversion';
const RESOLVE = `${CONVERSIONS_PATH}/resolve`;

const part = (name: string) => within(listPart(name));
const rows = (name: string) => rowsOf(part(name).getByRole('table')).map((cells) => cells.join(' | '));
const listed = (name: string, ...expected: string[]) => vi.waitFor(() => {
  const shown = rows(name).join('\n');
  expected.forEach((part) => expect(shown).toContain(part));
});
const tabs = () => screen.getAllByRole('tab').map((tab) => plain(tab.textContent));

/** The tab of a product, opened through its address. */
async function open(id: number, name: string, options: ProductPageOptions = {}) {
  const app = await renderProduct(id, name, options);
  await app.router.push(`/products/${id}?tab=conversions`);
  await screen.findByRole('region', { name: TEST });
  await vi.waitFor(() => expect(optionsOf('From unit').length).toBeGreaterThan(3));
  await listed(GLOBAL, 'Kilogram');
  return app;
}

/** What the test field answered, as read. */
const outcome = () => plain(section(TEST).getByRole('status').textContent).replaceAll(/\s+/g, ' ');

async function convert(user: User, { amount, from, to, barcode }:
{ amount?: string; from?: string; to?: string; barcode?: string }): Promise<void> {
  const field = (name: string) => section(TEST).getByRole('combobox', { name });
  if (amount !== undefined) {
    await replace(user, section(TEST).getByRole('textbox', { name: 'Amount' }), amount);
  }
  for (const [name, value] of [['From unit', from], ['To unit', to], ['Package with the barcode', barcode]] as const) {
    if (value !== undefined) {
      await vi.waitFor(() => expect(within(field(name)).getByRole('option', { name: value })).toBeInTheDocument());
      await user.selectOptions(field(name), value);
    }
  }
  await user.click(section(TEST).getByRole('button', { name: 'Convert' }));
}

describe('the conversions of a product (W04.3)', () => {
  it('W04.3, FM-U-1: its own, those of its barcodes with the way there, and the global ones by origin', async () => {
    const { user, router } = await open(1, 'Milk');
    await listed(OWN, 'Package', '4001234567893');
    expect(rows(OWN)).toHaveLength(1);
    expect(rows(GLOBAL)).toHaveLength(2);
    expect(part(OWN).queryByRole('button', { name: /^Actions for/ })).not.toBeInTheDocument();
    expect(part(GLOBAL).queryByRole('button', { name: /^Actions for/ })).not.toBeInTheDocument();
    expect(part(GLOBAL).getByRole('link', { name: 'Units and global conversions' })).toHaveAttribute('href', '/units');
    expect(screen.queryByRole('region', { name: /^Inherited from/ })).not.toBeInTheDocument();
    await user.click(part(OWN).getByRole('link', { name: '4001234567893' }));
    expect(await screen.findAllByRole('region', { name: 'Barcodes' })).not.toHaveLength(0);
    expect(router.currentRoute.value.query).toEqual({ tab: 'barcodes', barcode: '11' });
    await vi.waitFor(() => expect(screen.getByRole('heading', { level: 2, name: 'Barcodes' })).toHaveFocus());
  });

  it('W04.3, FM-U-3: a child names what it inherits from its parent, read-only, with the way there', async () => {
    const { user } = await open(4, 'Gouda');
    await listed('Inherited from “Cheese”', 'Package');
    expect(part('Inherited from “Cheese”').queryByRole('button', { name: /^Actions for/ })).not.toBeInTheDocument();
    await user.click(part('Inherited from “Cheese”').getByRole('link', { name: 'Conversions of “Cheese”' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Cheese' })).toBeInTheDocument();
    await listed(OWN, 'Package');
  });

  it('W04.3, FM-U-1: a new conversion belongs to the product, and the number in the tab follows', async () => {
    const { user, server, state } = await open(2, 'Flour');
    await vi.waitFor(() => expect(tabs()[1]).toBe('Units & conversions (0)'));
    await user.click(button('New conversion'));
    const dialog = within(await screen.findByRole('dialog', { name: 'New conversion for “Flour”' }));
    await vi.waitFor(() => expect(dialog.getAllByRole('option').length).toBeGreaterThan(5));
    await user.selectOptions(dialog.getByRole('combobox', { name: 'From unit' }), 'Package (pkg)');
    await user.type(dialog.getByRole('textbox', { name: /^Factor/ }), '500');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'To unit' }), 'Gram (g)');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await listed(OWN, 'Package');
    expect(await sent(server.requestsTo('POST', CONVERSIONS_PATH).at(-1)))
      .toEqual({ productId: 2, fromUnitId: 4, factor: 500, toUnitId: 1 });
    expect(state.locations.units.conversions.at(-1)).toMatchObject({ scope: 'PRODUCT', productId: 2 });
    await vi.waitFor(() => expect(tabs()[1]).toBe('Units & conversions (1)'));
    await expectFocusOnPage();
  });

  it('W04.3: a conversion of the product is changed and deleted', async () => {
    const { user, state } = await open(3, 'Cheese');
    await listed(OWN, 'Package');
    const name = plain(part(OWN).getByRole('button', { name: /^Actions for/ }).getAttribute('aria-label'))
      .replace('Actions for ', '');
    await chooseAction(user, listPart(OWN), name, 'Edit');
    const dialog = within(await screen.findByRole('dialog', { name: 'Edit conversion of “Cheese”' }));
    await vi.waitFor(() => expect(dialog.getByRole('textbox', { name: /^Factor/ })).toHaveValue('0.25'));
    await replace(user, dialog.getByRole('textbox', { name: /^Factor/ }), '0.5');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(state.locations.units.conversions.find(({ id }) => id === 24)?.factor).toBe(0.5));
    await listed(OWN, '0.5');
    const changed = name.replace('0.25', '0.5');
    await chooseAction(user, listPart(OWN), changed, 'Delete');
    await answerDeletion(user, changed);
    await vi.waitFor(() => expect(state.locations.units.conversions.some(({ id }) => id === 24)).toBe(false));
    await vi.waitFor(() => expect(tabs()[1]).toBe('Units & conversions (0)'));
    await expectFocusOnPage();
  });

  it('W04.3, W00.7: "back" with input in the dialog asks first', async () => {
    const { user, router } = await open(2, 'Flour');
    await user.click(button('New conversion'));
    const dialog = await screen.findByRole('dialog', { name: 'New conversion for “Flour”' });
    await user.type(within(dialog).getByRole('textbox', { name: /^Factor/ }), '5');
    const leaving = router.push('/products/2');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Keep editing' }));
    await leaving;
    expect(router.currentRoute.value.query).toEqual({ tab: 'conversions' });
    expect(within(dialog).getByRole('textbox', { name: /^Factor/ })).toHaveValue('5');
  });

  it('W04.3, Q-SEC-7: a reader sees all of it and tries it out, and can change nothing', async () => {
    const { user } = await open(3, 'Cheese', { permissions: READER });
    await listed(OWN, 'Package');
    expect(screen.queryByRole('button', { name: 'New conversion' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Actions for/ })).not.toBeInTheDocument();
    await convert(user, { from: 'Package (pkg)', to: 'Millilitre (ml)' });
    await vi.waitFor(() => expect(outcome()).toContain('There is no conversion'));
    expect(screen.queryByRole('button', { name: 'Create conversion' })).not.toBeInTheDocument();
  });
});

describe('the test of a conversion (W04.3, FM-U-3, FM-U-4)', () => {
  it('W04.3, FM-U-3, D32: the result with every step of the path, its conversion and where it applies', async () => {
    const { user, server } = await open(4, 'Gouda');
    await convert(user, { amount: '2', from: 'Package (pkg)', to: 'Gram (g)' });
    await vi.waitFor(() => expect(outcome()).toContain('2 pkg = 500 g'));
    const steps = within(section(TEST).getByRole('list', { name: 'Calculation' })).getAllByRole('listitem')
      .map((step) => plain(step.textContent));
    expect(steps).toHaveLength(2);
    expect(steps[0]).toMatch(/^Package → Kilogram: × 0\.25 \(1 Package = 0\.25 kg, .+\)$/);
    expect(steps[1]).toMatch(/^Kilogram → Gram: × 1,000 \(1 Kilogram = 1,000 g, .+\)$/);
    expect(outcome()).not.toMatch(/PARENT_PRODUCT|GLOBAL/);
    expect(Object.fromEntries(new URL(server.requestsTo('GET', RESOLVE).at(-1)?.url ?? '').searchParams))
      .toEqual({ productId: '4', amount: '2', from: '4', to: '1' });
  });

  it('FM-U-2: backwards it divides; the same unit needs no step', async () => {
    const { user } = await open(2, 'Flour');
    await convert(user, { amount: '500', from: 'Gram (g)', to: 'Kilogram (kg)' });
    await vi.waitFor(() => expect(outcome()).toContain('Gram → Kilogram: ÷ 1,000 (1 Kilogram = 1,000 g'));
    expect(outcome()).toContain('500 g = 0.5 kg');
    await convert(user, { to: 'Gram (g)' });
    await vi.waitFor(() => expect(outcome()).toContain('Both units are the same'));
  });

  it('W04.3, FM-P-4: starts with purchase and stock unit; the package of a barcode has its own conversion', async () => {
    const { user, server } = await open(1, 'Milk');
    expect(choice('From unit')).toHaveDisplayValue('Package (pkg)');
    expect(choice('To unit')).toHaveDisplayValue('Millilitre (ml)');
    await convert(user, {});
    await vi.waitFor(() => expect(outcome()).toContain('There is no conversion from “Package” to “Millilitre”'));
    await convert(user, { barcode: '4001234567893' });
    await vi.waitFor(() => expect(outcome()).toContain('1 pkg = 1,000 ml'));
    expect(new URL(server.requestsTo('GET', RESOLVE).at(-1)?.url ?? '').searchParams.get('barcode')).toBe('4001234567893');
  });

  it('FM-U-4: without a path the conversion is created from there; the test then runs again', async () => {
    const { user } = await open(2, 'Flour');
    await convert(user, { from: 'Package (pkg)', to: 'Gram (g)' });
    await user.click(await screen.findByRole('button', { name: 'Create conversion' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New conversion for “Flour”' }));
    await vi.waitFor(() => expect(dialog.getByRole('combobox', { name: 'To unit' })).toHaveDisplayValue('Gram (g)'));
    expect(dialog.getByRole('combobox', { name: 'From unit' })).toHaveDisplayValue('Package (pkg)');
    await user.type(dialog.getByRole('textbox', { name: /^Factor/ }), '750');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(outcome()).toContain('1 pkg = 750 g'));
    await expectFocusOnPage();
  });

  it('W04.3: a result that cannot be stored is said in words', async () => {
    const { user } = await open(2, 'Flour');
    await convert(user, { amount: '99999999999', from: 'Kilogram (kg)', to: 'Gram (g)' });
    await vi.waitFor(() => expect(outcome()).toContain('too large or too small'));
    expect(outcome()).not.toContain('CONVERSION');
  });

  it('W04.3, W00.7: missing input is marked and focused; new input takes the old result away', async () => {
    const { user, server } = await open(2, 'Flour');
    await user.clear(section(TEST).getByRole('textbox', { name: 'Amount' }));
    await user.click(button('Convert'));
    expect(text('Amount')).toHaveFocus();
    expect(text('Amount')).toBeInvalid();
    expect(choice('To unit')).toBeInvalid();
    expect(server.requestsTo('GET', RESOLVE)).toHaveLength(0);
    await convert(user, { amount: '1', from: 'Kilogram (kg)', to: 'Gram (g)' });
    await vi.waitFor(() => expect(outcome()).toContain('1 kg = 1,000 g'));
    await user.type(text('Amount'), '0');
    expect(section(TEST).queryByRole('status')).not.toBeInTheDocument();
  });

  it('W04.3: an answer about input changed meanwhile is not shown', async () => {
    const answers = holdAnswers('GET', RESOLVE);
    const { user } = await open(2, 'Flour', { before: answers.before });
    await convert(user, { from: 'Kilogram (kg)', to: 'Gram (g)' });
    await user.type(text('Amount'), '0');
    answers.open();
    await settle();
    expect(section(TEST).queryByRole('status')).not.toBeInTheDocument();
  });

  it('W04.3: a unit deleted by someone else is said at its field, in words', async () => {
    const { user, state } = await open(2, 'Flour');
    const { units } = state.locations.units;
    units.splice(units.findIndex(({ id }) => id === 8), 1);
    await convert(user, { from: 'Piece (pc)', to: 'Gram (g)' });
    await vi.waitFor(() => expect(choice('From unit')).toBeInvalid());
    expect(choice('From unit')).not.toHaveAccessibleDescription(/UNIT_UNKNOWN/);
  });

  it('W04.3: a failure that says nothing about the input goes to the notices', async () => {
    const { user } = await open(2, 'Flour', { arrange: (_state, server) => {
      server.on('GET', RESOLVE, () => new Response('', { status: 503 }));
    } });
    await convert(user, { from: 'Kilogram (kg)', to: 'Gram (g)' });
    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(section(TEST).queryByRole('status')).not.toBeInTheDocument();
  });

  it('W04.3: trying out is no change: leaving the page asks nothing', async () => {
    const { user, router } = await open(2, 'Flour');
    await user.type(text('Amount'), '5');
    await router.push('/products/3');
    expect(await screen.findByRole('heading', { level: 1, name: 'Cheese' })).toBeInTheDocument();
  });
});
