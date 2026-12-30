import { screen } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { settle } from '@/test/app';
import { pageBecomes, pageHas } from '@/test/events';
import { problemResponse } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { holdAnswers, plain, replace, sent } from '@/test/pageActions';
import {
  button, choice, expectFocusOnPage, optionsOf, renderProduct, text, type ProductPageOptions,
} from '@/test/products/productPages';
import type { ProductsState } from '@/test/products/productsServer';

const RESOLVE = '/api/v1/unit-conversions/resolve';
const [KILOGRAM, MILLILITRE, PACKAGE, PIECE] = [2, 3, 4, 8];
/** The fields name the unit they are in. */
const minStock = (unit: string) => text(`Minimum stock (${unit})`);
const quick = (unit: string) => text(`Quick consumption (${unit})`);
const describedBy = (field: HTMLElement) => (field.getAttribute('aria-describedby') ?? '').split(' ')
  .map((id) => plain(document.getElementById(id)?.textContent)).join(' ').trim();
const note = () => screen.queryByText(/^Minimum stock and quick consumption count in/)?.textContent ?? '';

/** Flour has 1,500 g as its minimum and 250 g as its quick consumption, and no stock. */
const flourWithAmounts = ({ products }: ProductsState): void => {
  Object.assign(products[1]!, { minStockAmount: 1500, quickConsumeAmount: 250 });
};
/** Milk is counted in packages, of which its barcode says the content. */
const milkInPackages = ({ products, stock }: ProductsState): void => {
  Object.assign(products[0]!, { stockUnitId: PACKAGE, purchaseUnitId: undefined, minStockAmount: undefined });
  stock.forEach((entry) => Object.assign(entry, { amount: 2 }));
};

async function open(id: number, name: string, options: ProductPageOptions = {}) {
  const app = await renderProduct(id, name, options);
  await pageBecomes(() => expect(optionsOf('Stock unit')).toContain('Gram'));
  await settle();
  return { ...app, lastPut: () => sent(app.server.requestsTo('PUT', app.path).at(-1)),
    puts: () => app.server.requestsTo('PUT', app.path).length,
    chooseUnit: async (unit: string) => {
      await app.user.selectOptions(choice('Stock unit'), unit);
      await settle();
    },
    save: async () => {
      await app.user.click(button('Save'));
      await settle();
    } };
}

describe('another stock unit in the master data of a product (W04.2, FM-U-6, D68)', () => {
  it('FM-U-6: the server converts both amounts at once; the fields say from what, and both are sent', async () => {
    const { chooseUnit, save, lastPut, stored, server } = await open(2, 'Flour', { arrange: flourWithAmounts });
    await chooseUnit('Kilogram');
    await vi.waitFor(() => expect(minStock('kg')).toHaveValue('1.5'));
    expect(quick('kg')).toHaveValue('0.25');
    expect(describedBy(minStock('kg'))).toBe('Converted from 1,500 Gram.');
    expect(server.requestsTo('GET', RESOLVE).map(({ url }) => new URL(url).search)).toEqual([
      '?productId=2&amount=1500&from=1&to=2', '?productId=2&amount=250&from=1&to=2']);
    expect(note()).toContain('count in Kilogram from now on');
    expect(note(), 'Flour has neither stock nor bookings').not.toContain('still in stock');
    await save();
    expect(await lastPut()).toMatchObject({ stockUnitId: KILOGRAM, minStockAmount: 1.5, quickConsumeAmount: 0.25 });
    expect(stored()).toMatchObject({ stockUnitId: KILOGRAM, minStockAmount: 1.5 });
    expect([note(), describedBy(minStock('kg'))]).toEqual(['', '']);
  });

  it('FM-U-6: what happens to the stock is said before saving; the open entries follow, by their barcode too', async () => {
    const { chooseUnit, save, state, user } = await open(1, 'Milk');
    await chooseUnit('Package');
    expect(note()).toContain('Whatever is still in stock is converted from Millilitre to Package when you save. Used-up stock and past bookings keep Millilitre.');
    await user.click(button('Go on without “Minimum stock”'));
    await save();
    expect(state.stock.filter(({ productId }) => productId === 1).map(({ amount }) => amount)).toEqual([2, 0.5]);
    await expectFocusOnPage();
  });

  it('FM-U-6: without a way the field asks for the amount again with the one before; the old number is never sent', async () => {
    const { chooseUnit, save, lastPut, puts, user } = await open(2, 'Flour', { arrange: flourWithAmounts });
    await chooseUnit('Piece');
    await pageBecomes(() => expect(describedBy(minStock('pc')))
      .toBe('There is no conversion for 1,500 Gram to Piece. Please enter the amount in Piece, or go on without it.'));
    expect([minStock('pc'), quick('pc')].map((field) => (field as HTMLInputElement).value)).toEqual(['', '']);
    await save();
    expect(puts()).toBe(0);
    expect(minStock('pc')).toHaveFocus();
    await user.type(minStock('pc'), '3');
    await user.click(button('Go on without “Quick consumption”'));
    await expectFocusOnPage();
    expect(screen.queryByRole('button', { name: /^Go on without/ })).toBeNull();
    await save();
    expect(await lastPut()).toMatchObject({ stockUnitId: PIECE, minStockAmount: 3 });
    expect(await lastPut()).not.toHaveProperty('quickConsumeAmount');
  });

  it('FM-U-6: the way back brings back what was entered, and nothing is changed any more', async () => {
    const { chooseUnit, puts, router } = await open(2, 'Flour', { arrange: flourWithAmounts });
    await chooseUnit('Piece');
    await chooseUnit('Kilogram'); // converted from what was entered, not from the empty field
    await vi.waitFor(() => expect(minStock('kg')).toHaveValue('1.5'));
    await chooseUnit('Gram');
    expect([minStock('g'), quick('g')].map((field) => (field as HTMLInputElement).value)).toEqual(['1500', '250']);
    expect(note()).toBe('');
    await router.push('/products'); // no question about unsaved changes
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(puts()).toBe(0);
  });

  it('FM-U-6: an amount corrected after the conversion is the user\'s, in the unit it was entered in', async () => {
    const { chooseUnit, user } = await open(2, 'Flour', { arrange: flourWithAmounts });
    await chooseUnit('Kilogram');
    await vi.waitFor(() => expect(minStock('kg')).toHaveValue('1.5'));
    await replace(user, minStock('kg'), '2');
    expect(describedBy(minStock('kg'))).toBe('');
    await chooseUnit('Gram');
    await vi.waitFor(() => expect(minStock('g')).toHaveValue('2000'));
    expect(quick('g')).toHaveValue('250');
  });

  it('FM-U-6: an amount typed while the server converts is kept; until then nothing is saved', async () => {
    const held = holdAnswers('GET', RESOLVE);
    const { chooseUnit, save, puts, user } = await open(2, 'Flour', { arrange: flourWithAmounts, before: held.before });
    await chooseUnit('Kilogram');
    await save();
    expect(puts()).toBe(0);
    expect(describedBy(quick('kg'))).toBe('250 Gram is being converted to Kilogram. Please wait a moment or enter the amount.');
    await user.type(minStock('kg'), '7');
    held.open();
    await vi.waitFor(() => expect(quick('kg')).toHaveValue('0.25'));
    expect(minStock('kg')).toHaveValue('7');
    expect(describedBy(minStock('kg'))).toBe('');
  });

  it('FM-U-6: a conversion that is out of range, or cannot be asked for, says so; the reason follows the language', async () => {
    const { chooseUnit, server, user } = await open(2, 'Flour', { arrange: ({ products }) => {
      Object.assign(products[1]!, { minStockAmount: 0.01, quickConsumeAmount: 250 });
    } });
    server.on('GET', RESOLVE, (request) => (new URL(request.url).searchParams.get('amount') === '250'
      ? problemResponse(503, 'UNAVAILABLE', 'Not now.') : problemResponse(422, 'CONVERSION_OUT_OF_RANGE', 'Too small.')));
    await chooseUnit('Kilogram');
    await pageBecomes(() => expect(describedBy(minStock('kg'))).toMatch(/^0\.01 Gram would be too small or too large in Kilogram\./));
    expect(describedBy(quick('kg'))).toMatch(/^250 Gram could not be converted to Kilogram\./);
    await switchLanguage(server, user, 'Deutsch');
    expect(describedBy(text('Mindestbestand (kg)'))).toMatch(/^0,01 Gram wäre in Kilogram zu klein oder zu groß\./);
  });

  it('FM-P-4, D68: the unit of the packages is entered as the purchase unit, visibly, and goes with the change', async () => {
    const { chooseUnit, save, stored, state } = await open(1, 'Milk', { arrange: milkInPackages });
    await chooseUnit('Millilitre');
    await pageHas(() => (note().includes(' The barcodes say how much one Package holds.') ? true : undefined));
    expect(choice('Purchase unit')).toHaveDisplayValue('Package');
    await chooseUnit('Package');
    expect(choice('Purchase unit')).toHaveDisplayValue('As the stock unit');
    await chooseUnit('Millilitre');
    await vi.waitFor(() => expect(choice('Purchase unit')).toHaveDisplayValue('Package'));
    await save();
    expect(stored()).toMatchObject({ stockUnitId: MILLILITRE, purchaseUnitId: PACKAGE });
    expect(state.stock.filter(({ productId }) => productId === 1).map(({ amount }) => amount)).toEqual([2000, 2000]);
  });

  it('FM-P-4, D68: without the unit of the packages the server refuses, at the purchase unit, and names the way out', async () => {
    const { chooseUnit, save, stored, user } = await open(1, 'Milk', { arrange: milkInPackages });
    await chooseUnit('Millilitre');
    await vi.waitFor(() => expect(choice('Purchase unit')).toHaveDisplayValue('Package'));
    await user.selectOptions(choice('Purchase unit'), 'As the stock unit');
    expect(note()).not.toContain('The barcodes say');
    await save();
    expect(describedBy(choice('Purchase unit'))).toContain('Package has to stay as the purchase unit');
    expect(choice('Purchase unit')).toHaveFocus();
    expect(stored().stockUnitId).toBe(PACKAGE);
  });

  it('FM-U-3, D68: another purchase unit alone is refused at its field while stock is recorded in packages; the input stays', async () => {
    const { save, stored, user } = await open(1, 'Milk', { arrange: ({ recordedPackages }) => {
      recordedPackages.push({ barcodeId: 11, unitId: PACKAGE });
    } });
    await user.selectOptions(choice('Purchase unit'), 'Piece');
    await save();
    expect(describedBy(choice('Purchase unit'))).toContain('are recorded in Package, and only the barcodes say how much one Package holds.');
    expect(choice('Purchase unit')).toHaveFocus();
    expect(choice('Purchase unit')).toHaveDisplayValue('Piece');
    expect(stored().purchaseUnitId).toBe(PACKAGE);
    await user.selectOptions(choice('Purchase unit'), 'Package');
    expect(choice('Purchase unit')).toBeValid();
  });

  it('W04.3, FM-U-3, D68: a conversion of the product into exactly the same content is the way out the refusal names', async () => {
    const { save, stored, user } = await open(1, 'Milk', { arrange: ({ recordedPackages, locations }) => {
      recordedPackages.push({ barcodeId: 11, unitId: PACKAGE });
      locations.units.conversions.push({ id: 70, version: 0, scope: 'PRODUCT', productId: 1, fromUnitId: PACKAGE, factor: 1000, toUnitId: MILLILITRE });
    } });
    await user.selectOptions(choice('Purchase unit'), 'Piece');
    await save();
    expect(choice('Purchase unit')).toBeValid();
    await vi.waitFor(() => expect(stored().purchaseUnitId).not.toBe(PACKAGE));
  });

  it('FM-U-6, D68: stock without a way into the unit refuses the change at the stock unit; the input stays', async () => {
    const { chooseUnit, save, stored, user } = await open(1, 'Milk');
    await chooseUnit('Piece');
    await user.type(minStock('pc'), '4');
    await save();
    expect(describedBy(choice('Stock unit'))).toContain('there is no conversion from Millilitre to Piece');
    expect(choice('Stock unit')).toHaveFocus();
    expect(minStock('pc')).toHaveValue('4');
    expect(stored().stockUnitId).toBe(MILLILITRE);
  });

  it('FM-U-6, D68: an amount of the stock too small to be stored refuses it at the stock unit', async () => {
    const { chooseUnit, save } = await open(2, 'Flour', { arrange: ({ products, stock }) => {
      products[1]!.stockEntries = 1;
      stock.push({ id: 60, productId: 2, amount: 0.01, locationId: 1 });
    } });
    await chooseUnit('Kilogram');
    await save();
    expect(describedBy(choice('Stock unit'))).toContain('would be too small or too large to be stored when converted from Gram');
  });

  it('FM-U-6: an amount left out comes back with its unit; a saved one is never lost by looking at another unit', async () => {
    const { chooseUnit, save, stored, user } = await open(2, 'Flour', { arrange: flourWithAmounts });
    await chooseUnit('Piece');
    await user.click(button('Go on without “Minimum stock”'));
    await chooseUnit('Kilogram');
    expect(minStock('kg'), 'left out stays left out in a third unit').toHaveValue('');
    await vi.waitFor(() => expect(quick('kg')).toHaveValue('0.25'));
    await chooseUnit('Gram');
    expect(minStock('g')).toHaveValue('1500');
    await replace(user, text('Name'), 'Fine flour');
    await save();
    expect(stored()).toMatchObject({ name: 'Fine flour', stockUnitId: 1, minStockAmount: 1500, quickConsumeAmount: 250 });
  });

  it('FM-U-6: what was typed comes back, also when its conversion happens to equal the saved number', async () => {
    const { chooseUnit, user } = await open(2, 'Flour', { arrange: ({ products }) => {
      Object.assign(products[1]!, { minStockAmount: 1 });
    } });
    await replace(user, minStock('g'), '1000');
    await chooseUnit('Kilogram');
    await vi.waitFor(() => expect(minStock('kg')).toHaveValue('1'));
    await chooseUnit('Gram');
    expect(minStock('g')).toHaveValue('1000');
  });

  it('FM-U-6: an amount the field refuses is not asked for and stays as typed; nothing is 0 in every unit', async () => {
    const { chooseUnit, server, user } = await open(2, 'Flour', { arrange: ({ products }) => {
      Object.assign(products[1]!, { minStockAmount: 0 });
    } });
    await user.type(quick('g'), '1.23456');
    await chooseUnit('Piece');
    expect(minStock('pc')).toHaveValue('0');
    expect(quick('pc')).toHaveValue('1.23456');
    expect(quick('pc')).toBeInvalid();
    expect(server.requestsTo('GET', RESOLVE)).toEqual([]);
  });

  it('FM-U-6: the answer for a unit given up again counts no more, whenever it comes', async () => {
    const heldFor = (unit: number) => holdAnswers('GET', RESOLVE, ({ url }) => new URL(url).searchParams.get('to') === String(unit));
    const [toKilogram, toPiece] = [heldFor(KILOGRAM), heldFor(PIECE)];
    const { chooseUnit } = await open(2, 'Flour', { arrange: flourWithAmounts, before: (server) => {
      toKilogram.before(server);
      toPiece.before(server);
    } });
    await chooseUnit('Kilogram');
    await chooseUnit('Piece');
    toKilogram.open();
    await settle();
    expect(minStock('pc')).toHaveValue('');
    toPiece.open();
    await pageBecomes(() => expect(describedBy(minStock('pc'))).toContain('There is no conversion for 1,500 Gram to Piece.'));
  });

  describe('the unit of the packages (FM-P-4, D68)', () => {
    const BARCODE_CONVERSIONS = '/api/v1/unit-conversions';
    const holdPackages = () => holdAnswers('GET', BARCODE_CONVERSIONS, ({ url }) => new URL(url).searchParams.get('scope') === 'BARCODE');

    it('FM-P-4: is not entered any more once the change was given up', async () => {
      const held = holdPackages();
      const { chooseUnit, user } = await open(1, 'Milk', { arrange: milkInPackages, before: held.before });
      await chooseUnit('Millilitre');
      await user.click(button('Cancel'));
      held.open();
      await settle();
      expect(choice('Stock unit')).toHaveDisplayValue('Package');
      expect(choice('Purchase unit')).toHaveDisplayValue('As the stock unit');
    });

    it('FM-P-4: does not replace a purchase unit chosen meanwhile', async () => {
      const held = holdPackages();
      const { chooseUnit, user } = await open(1, 'Milk', { arrange: milkInPackages, before: held.before });
      await chooseUnit('Millilitre');
      await user.selectOptions(choice('Purchase unit'), 'Kilogram');
      held.open();
      await settle();
      expect(choice('Purchase unit')).toHaveDisplayValue('Kilogram');
    });

    it('FM-P-4: is only the unit the barcodes tell their content for', async () => {
      const { chooseUnit, server, user } = await open(1, 'Milk'); // counted in millilitres, bought in packages
      await user.selectOptions(choice('Purchase unit'), 'As the stock unit');
      const reads = server.requestsTo('GET', BARCODE_CONVERSIONS).length;
      await chooseUnit('Gram');
      await vi.waitFor(() => expect(server.requestsTo('GET', BARCODE_CONVERSIONS).length).toBeGreaterThan(reads));
      await settle();
      expect(choice('Purchase unit')).toHaveDisplayValue('As the stock unit');
    });

    it('FM-P-4: an inactive one is not entered, because the form refuses it; the page says what can be done', async () => {
      const { chooseUnit } = await open(1, 'Milk', { arrange: (state) => {
        milkInPackages(state);
        Object.assign(state.locations.units.units.find(({ id }) => id === PACKAGE)!, { active: false });
      } });
      await chooseUnit('Millilitre');
      await pageHas(() => (note().includes('but the unit is inactive. Activate it under “Units” first, or keep the stock unit.') ? true : undefined));
      expect(choice('Purchase unit')).toHaveDisplayValue('As the stock unit');
      await chooseUnit('Package (inactive)');
      expect(note()).toBe('');
    });
  });

  it('W00.7: "Cancel" gives back unit and amounts', async () => {
    const { chooseUnit, user } = await open(2, 'Flour', { arrange: flourWithAmounts });
    await chooseUnit('Piece');
    await user.click(button('Cancel'));
    await settle();
    expect(minStock('g')).toHaveValue('1500');
    expect([note(), describedBy(minStock('g'))]).toEqual(['', '']);
  });
});
