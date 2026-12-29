import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { UnitRef } from '@/api';
import {
  chooseAnother, chooseProduct, confirmation, entryRadios, findProduct, openFromMenu, pressButton, renderBooking,
  openFromButton, renderEntries, renderStockForBooking, said, UNDOER,
} from '@/test/booking/bookingPages';
import { stockChanged } from '@/shared/booking';
import { PREVIEW_DELAY_MS } from '@/shared/booking/form';
import { bookingsTo, CONSUMPTIONS, PACK, SPOILAGES, UNITS, type BookingState } from '@/test/booking/bookingServer';
import { CORRECTIONS } from '@/test/booking/entryServer';
import { PURCHASES } from '@/test/booking/stockInServer';
import { pageBecomes, pageHas, removed } from '@/test/events';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { invalid, problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, replace, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { GRAM, MILLILITRE, removeEntry } from '@/test/stock/stockServer';

/** FM-U-4, FM-U-5, D73 (c): every amount of a dialog offers the units of the server, no others. */
const UNITS_OF_MILK = '/api/v1/products/1/units';
const keys = simulateKeys();
const LITRE: UnitRef = { id: 9, name: 'Litre', namePlural: 'Litres', abbreviation: 'l', decimals: 2, kind: 'VOLUME' };
/** Not the order in which a form would put them: it proposes nothing and is kept. */
const ANSWER = [LITRE, PACK, MILLILITRE];
const OFFERED = ['Litre (l)', 'Package (pack)', 'ml'];
const unitFields = () => screen.getAllByRole<HTMLSelectElement>('combobox', { name: 'Unit' });
const optionsOf = (field: HTMLElement) => within(field).getAllByRole('option')
  .map(({ textContent }) => textContent.trim());
const amount = () => screen.getByRole('textbox', { name: 'Amount' });
const asked = (server: FakeServer) => server.requestsTo('GET', UNITS_OF_MILK).map(({ url }) => new URL(url).search);
const answering = (_state: BookingState, server: FakeServer): void => {
  server.on('GET', UNITS_OF_MILK, () => jsonResponse(ANSWER));
};
/** The first entry of Milk came with the package 11. */
const ofPackage = (state: BookingState, server: FakeServer): void => {
  answering(state, server);
  Object.assign(state.stock.products[0]?.entries[0]?.entry ?? {}, { productBarcodeId: 11 });
};

async function scan(user: User, code: string): Promise<void> {
  keys.likeScanner();
  await user.keyboard(`${code}{Enter}`);
  keys.likePerson();
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('the units an amount can be entered in (FM-U-4, FM-U-5)', () => {
  it.each([
    ['consumption', '/bookings/consumption', false], ['spoilage', '/bookings/spoilage', true],
    ['opening', '/bookings/opening', true],
    ['transfer', '/bookings/transfer', true], ['split', '/bookings/split', false],
    ['state change', '/bookings/state-change', true],
  ])('FM-U-5: %s offers those the server names for product and package, asked once; the stock unit stays chosen',
    async (_name, path, isWholeFirst) => {
      const { user, server } = await renderBooking(path, { arrange: (state, fake) => {
        ofPackage(state, fake);
        removeEntry(state.stock, 102);
      } });
      await chooseProduct(user, 'Milk');
      if (path.endsWith('consumption')) {
        await user.click(entryRadios()[1] as HTMLElement);
      }
      if (isWholeFirst) {
        await user.click(await pageHas(() => screen.queryByRole('checkbox', { name: /whole entry/ }) ?? undefined));
      }
      await pageBecomes(() => unitFields()
        .forEach((field) => expect(optionsOf(field).filter((text) => !text.startsWith('Choose'))).toEqual(OFFERED)));
      unitFields().forEach((field) => expect(field).toHaveDisplayValue('ml'));
      expect(asked(server).filter((query) => query === '?productBarcodeId=11')).toHaveLength(1);
      // the consumption asked for the product before an entry was chosen
      expect(asked(server).length).toBeLessThanOrEqual(2);
    });

  it('FM-U-5, D59: the correction of an amount offers them too', async () => {
    const { user, server } = await renderEntries({ arrange: ofPackage });
    await openFromMenu(user, 'Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI, due 12/20/2026', 'Correct amount');
    await pageBecomes(() => expect(optionsOf(unitFields()[0] as HTMLElement)).toEqual(OFFERED));
    expect(asked(server)).toEqual(['?productBarcodeId=11']);
    expect(bookingsTo(server, CORRECTIONS)).toEqual([]);
  });

  it('FM-U-5, W19.5: each entry of a purchase has the units of its own package, each read once', async () => {
    const { user, server } = await renderBooking('/bookings/purchase', { arrange: (state) => {
      state.barcodes.push({ id: 12, productId: 1, code: '4009999999990', content: 1500 });
    } });
    await scan(user, '4001234567893');
    await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('Package (pack)'));
    await scan(user, '4009999999990');
    await pageBecomes(() => expect(unitFields()).toHaveLength(2));
    await scan(user, '4001234567893');
    await pageBecomes(() => expect(screen.getAllByRole('textbox', { name: 'Amount' })[0]).toHaveValue('2'));
    expect(asked(server).filter((query) => query !== '').sort())
      .toEqual(['?productBarcodeId=11', '?productBarcodeId=12']);
  });

  it('FM-U-5, W19.5: a purchase unit that converts by its barcode only is proposed with it, else the stock unit',
    async () => {
    const { user, server } = await renderBooking('/bookings/purchase', { arrange: ({ barcodes, details }) => {
      details[2] = { ...details[2], purchaseUnit: PACK };
      barcodes.push({ id: 12, productId: 2, code: 'FLOUR-500', content: 500 });
    } });
    await findProduct(user, 'Flour');
    await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('g'));
    expect(optionsOf(unitFields()[0] as HTMLElement)).toEqual(['g']);
    await user.type(amount(), '250');
    await said('Goes into the stock as 250 g');
    await pressButton(user, 'Book purchase');
    await confirmation('Purchased: 250 g Flour');
    expect(await sent(bookingsTo(server, PURCHASES)[0]))
      .toMatchObject({ lines: [{ productId: 2, amount: 250, unit: '1' }] });
    await scan(user, 'FLOUR-500');
    await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('Package (pack)'));
  });

  describe('W19.5: a purchase whose units are not there', () => {
    const UNITS_OF_FLOUR = '/api/v1/products/2/units';
    const [PROPOSED, LOADING] = ['Proposed', 'The units of the product are being loaded.'];
    const NO_CONVERSION = /There is no conversion/;
    const NOT_LOADED = 'This time nothing was booked: the units of the product had not been loaded yet.';
    /** Flour is bought in packages, which convert by their barcode only. */
    const boughtInPackages = ({ barcodes, details }: BookingState): void => {
      details[2] = { ...details[2], purchaseUnit: PACK };
      barcodes.push({ id: 12, productId: 2, code: 'FLOUR-500', content: 500 });
    };

    it('FM-U-5: a failure is said with "try again"; the stock unit is proposed and can be booked', async () => {
      const { user, server } = await renderBooking('/bookings/purchase', { arrange: (state, fake) => {
        boughtInPackages(state);
        fake.on('GET', UNITS_OF_FLOUR, () => problem(500, 'INTERNAL_ERROR'));
      } });
      await findProduct(user, 'Flour');
      await said('The units of the product could not be loaded.');
      await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('g'));
      expect(unitFields()[0]).toHaveAccessibleDescription(PROPOSED);
      await user.type(amount(), '3');
      await said('Goes into the stock as 3 g');
      expect(document.body).not.toHaveTextContent(NO_CONVERSION);
      await pressButton(user, 'Book purchase');
      await confirmation('Purchased: 3 g Flour');
      expect(await sent(bookingsTo(server, PURCHASES)[0]))
        .toMatchObject({ lines: [{ productId: 2, amount: 3, unit: '1' }] });
    });

    it('D62: after "try again" the purchase unit is proposed, but never in place of the one an amount was typed beside',
      async () => {
      let isDown = true;
      const { user, server } = await renderBooking('/bookings/purchase', { arrange: (_state, fake) => {
        const answer = fake.handlerFor('GET', UNITS_OF_MILK);
        fake.on('GET', UNITS_OF_MILK, (request) => (isDown ? problem(500, 'INTERNAL_ERROR') : answer(request)));
      } });
      await findProduct(user, 'Milk');
      await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('ml'));
      await user.type(amount(), '3');
      isDown = false;
      await pressButton(user, 'Try again');
      await pageBecomes(() => expect(optionsOf(unitFields()[0] as HTMLElement)).toContain('Package (pack)'));
      await said('Goes into the stock as 3 ml');
      expect(unitFields()[0]).toHaveDisplayValue('ml');
      await user.clear(amount());
      await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('Package (pack)'));
      expect(bookingsTo(server, PURCHASES)).toEqual([]);
    });

    it('FM-U-5: while they are loading that is said, none is proposed or refused; a press says what it waits for',
      async () => {
      const held = holdAnswers('GET', UNITS_OF_FLOUR);
      const { user, server } = await renderBooking('/bookings/purchase', { arrange: (state, fake) => {
        boughtInPackages(state);
        held.before(fake);
      } });
      await findProduct(user, 'Flour');
      await user.type(amount(), '3');
      await pageBecomes(() => expect(unitFields()[0]).toHaveAccessibleDescription(LOADING));
      // the input has rested: a preview would be asked now
      await new Promise((resolve) => { setTimeout(resolve, 2 * PREVIEW_DELAY_MS); });
      expect(unitFields()[0]).toHaveDisplayValue([]);
      expect(optionsOf(unitFields()[0] as HTMLElement)).toContain('g');
      await pressButton(user, 'Book purchase');
      await said(NOT_LOADED);
      expect(document.body).not.toHaveTextContent(NO_CONVERSION);
      held.open();
      await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('g'));
      expect(unitFields()[0]).toHaveAccessibleDescription(PROPOSED);
      expect(bookingsTo(server, PURCHASES)).toEqual([]);
      await pressButton(user, 'Book purchase');
      await confirmation('Purchased: 3 g Flour');
      const asked = await Promise.all(server.requestsTo('POST', PURCHASES)
        .map(sent)) as { lines: { unit?: string }[] }[];
      // never without a unit, the previews included: the server would propose the package it then refuses
      expect(asked.flatMap(({ lines }) => lines.map(({ unit }) => unit))).toEqual(asked.map(() => '1'));
    });

    it('W00.7: a press that found no units is no save: the dialog can be closed at once', async () => {
      const held = holdAnswers('GET', UNITS_OF_FLOUR);
      const { user, server } = await renderStockForBooking({ arrange: (state, fake) => {
        boughtInPackages(state);
        held.before(fake);
      } });
      const dialog = await openFromButton(user, 'Book stock', 'Purchase');
      await user.type(within(dialog).getByRole('searchbox'), 'Flour{Enter}');
      await pageHas(() => within(dialog).queryByText('Flour', { selector: 'strong' }) ?? undefined);
      await user.type(amount(), '3');
      await pressButton(user, 'Book purchase');
      await said(NOT_LOADED);
      await user.keyboard('{Escape}');
      const question = await pageHas(() => screen.queryByRole('alertdialog') ?? undefined);
      await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
      await removed(dialog);
      held.open();
      expect(bookingsTo(server, PURCHASES)).toEqual([]);
    });

    it('W19.5: after such a press the stock unit can be chosen and booked, without the units', async () => {
      const held = holdAnswers('GET', UNITS_OF_FLOUR);
      const { user, server } = await renderBooking('/bookings/purchase', { arrange: (state, fake) => {
        boughtInPackages(state);
        held.before(fake);
      } });
      await findProduct(user, 'Flour');
      await user.type(amount(), '3');
      await pressButton(user, 'Book purchase');
      await said(NOT_LOADED);
      await user.selectOptions(unitFields()[0] as HTMLElement, 'g');
      expect(document.body).not.toHaveTextContent(NOT_LOADED);
      await said('Goes into the stock as 3 g');
      await pressButton(user, 'Book purchase');
      await confirmation('Purchased: 3 g Flour');
      expect(bookingsTo(server, PURCHASES)).toHaveLength(1);
    });

    it('FM-U-5: which unit is usual is known only with the product: until then none is proposed', async () => {
      const held = holdAnswers('GET', '/api/v1/products/1');
      const { user, server } =
        await renderBooking('/bookings/purchase', { arrange: (_state, fake) => held.before(fake) });
      await findProduct(user, 'Milk');
      await user.type(amount(), '3');
      await pageBecomes(() => expect(optionsOf(unitFields()[0] as HTMLElement)).toContain('Package (pack)'));
      await new Promise((resolve) => { setTimeout(resolve, 2 * PREVIEW_DELAY_MS); });
      expect(unitFields()[0]).toHaveDisplayValue([]);
      expect(unitFields()[0]).toHaveAccessibleDescription(LOADING);
      expect(server.requestsTo('POST', PURCHASES)).toEqual([]);
      held.open();
      await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('Package (pack)'));
      expect(amount()).toHaveValue('3');
    });

    it('FM-U-5: a product whose usual unit cannot be read is proposed in its stock unit', async () => {
      const { user, server } = await renderBooking('/bookings/purchase', { arrange: (_state, fake) => {
        const answer = fake.handlerFor('GET', '/api/v1/products/1');
        // the fake itself still knows the product (no `Accept-Language`), as the server does
        fake.on('GET', '/api/v1/products/1', (request) => (request.headers.has('Accept-Language')
          ? problem(500, 'INTERNAL_ERROR') : answer(request)));
      } });
      await findProduct(user, 'Milk');
      await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('ml'));
      expect(unitFields()[0]).toHaveAccessibleDescription(PROPOSED);
      const previews = await Promise.all(server.requestsTo('POST', PURCHASES).map(sent));
      expect(previews).toEqual([{ lines: [{ productId: 1, unit: String(MILLILITRE.id) }] }]);
    });

    it('D62: a proposed unit that is refused when it is booked stays beside its amount until the user chooses another',
      async () => {
      const { user, server } = await renderBooking('/bookings/purchase');
      await findProduct(user, 'Milk');
      await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('Package (pack)'));
      await user.type(amount(), '3');
      await said('Goes into the stock as');
      server.on('GET', UNITS_OF_MILK, () => jsonResponse([MILLILITRE]));
      server.on('POST', PURCHASES, () => invalid({ field: 'lines[0].unit', code: 'CONVERSION_NOT_FOUND' }));
      await pressButton(user, 'Book purchase');
      await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('Package (pack) (not possible)'));
      expect(optionsOf(unitFields()[0] as HTMLElement)).toContain('ml');
      expect(amount()).toHaveValue('3');
    });
  });

  it.each([
    ['consumption', '/bookings/consumption', false], ['spoilage', '/bookings/spoilage', true],
    ['opening', '/bookings/opening', true],
    ['transfer', '/bookings/transfer', true], ['split', '/bookings/split', false],
    ['state change', '/bookings/state-change', true],
  ])('FM-U-5: %s says that the units are loading; the stock unit is there', async (_name, path, isWholeFirst) => {
    const held = holdAnswers('GET', UNITS_OF_MILK);
    const { user } = await renderBooking(path, { arrange: (state, fake) => {
      removeEntry(state.stock, 102);
      held.before(fake);
    } });
    await chooseProduct(user, 'Milk');
    if (isWholeFirst) {
      await user.click(await pageHas(() => screen.queryByRole('checkbox', { name: /whole entry/ }) ?? undefined));
    }
    const loading = 'The units of the product are being loaded.';
    await pageBecomes(() => unitFields().forEach((field) => expect(field).toHaveAccessibleDescription(loading)));
    unitFields().forEach((field) => expect(field).toHaveDisplayValue('ml'));
    held.open();
    await pageBecomes(() => unitFields().forEach((field) => expect(field).not.toHaveAccessibleDescription(loading)));
  });

  it('FM-U-5, D59: the correction of an amount says it too', async () => {
    const held = holdAnswers('GET', UNITS_OF_MILK);
    const { user } = await renderEntries({ arrange: (_state, fake) => held.before(fake) });
    await openFromMenu(user, 'Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI, due 12/20/2026', 'Correct amount');
    await pageBecomes(() => expect(unitFields()[0])
      .toHaveAccessibleDescription('The units of the product are being loaded.'));
    held.open();
    await pageBecomes(() => expect(unitFields()[0])
      .not.toHaveAccessibleDescription('The units of the product are being loaded.'));
  });

  it('FM-U-4: a unit that no longer converts when it is booked is read again, stays named and is refused',
    async () => {
    const { user, server } = await renderBooking('/bookings/consumption');
    await chooseProduct(user, 'Milk');
    await pageBecomes(() => expect(optionsOf(unitFields()[0] as HTMLElement)).toContain('Package (pack)'));
    await user.type(amount(), '1');
    await user.selectOptions(unitFields()[0] as HTMLElement, 'Package (pack)');
    const book = server.handlerFor('POST', CONSUMPTIONS);
    server.on('POST', CONSUMPTIONS, () => invalid({ field: 'lines[0].unit', code: 'CONVERSION_NOT_FOUND' }));
    server.on('GET', UNITS_OF_MILK, () => jsonResponse([MILLILITRE]));
    await pressButton(user, 'Consume');
    await pageBecomes(() => expect(optionsOf(unitFields()[0] as HTMLElement))
      .toEqual(['ml', 'Package (pack) (not possible)']));
    const before = bookingsTo(server, CONSUMPTIONS).length;
    await pressButton(user, 'Consume');
    await pageBecomes(() => expect(unitFields()[0]).toHaveAccessibleDescription(/cannot be entered in this unit/));
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(before);
    server.on('POST', CONSUMPTIONS, book);
    await user.selectOptions(unitFields()[0] as HTMLElement, 'ml');
    await pressButton(user, 'Consume');
    await confirmation('Consumed: 1 ml Milk');
  });

  it('FM-BK-6, FM-U-4: what was sent without an answer can be repeated, also when its unit is not offered any more',
    async () => {
    const { user, server } = await renderBooking('/bookings/consumption');
    await chooseProduct(user, 'Milk');
    await pageBecomes(() => expect(optionsOf(unitFields()[0] as HTMLElement)).toContain('Package (pack)'));
    await user.type(amount(), '1');
    await user.selectOptions(unitFields()[0] as HTMLElement, 'Package (pack)');
    const book = server.handlerFor('POST', CONSUMPTIONS);
    server.on('POST', CONSUMPTIONS, async (request) => {
      await book(request);
      return problem(502, 'INTERNAL_ERROR');
    });
    await pressButton(user, 'Consume');
    await said('Nobody knows whether this was booked.');
    server.on('POST', CONSUMPTIONS, () => invalid({ field: 'lines[0].unit', code: 'CONVERSION_NOT_FOUND' }));
    server.on('GET', UNITS_OF_MILK, () => jsonResponse([MILLILITRE]));
    await replace(user, amount(), '2');
    await pressButton(user, 'Consume');
    await pageBecomes(() => expect(unitFields()[0]).toHaveDisplayValue('Package (pack) (not possible)'));
    server.on('POST', CONSUMPTIONS, book);
    await replace(user, amount(), '1');
    await pressButton(user, 'Consume');
    await confirmation('Milk');
    const keysSent = bookingsTo(server, CONSUMPTIONS).map(({ headers }) => headers.get('Idempotency-Key'));
    expect(keysSent.at(-1)).toBe(keysSent[0]);
  });

  it('FM-P-4, FM-U-5: a scanned package is entered as its content where the purchase unit cannot be entered for it',
    async () => {
    const { user } = await renderBooking('/bookings/purchase', { arrange: ({ barcodes, details }, fake) => {
      details[2] = { ...details[2], purchaseUnit: PACK };
      barcodes.push({ id: 12, productId: 2, code: 'FLOUR-500', content: 500 });
      fake.on('GET', '/api/v1/products/2/units', () => jsonResponse([GRAM]));
    } });
    await scan(user, 'FLOUR-500');
    await pageBecomes(() => expect(amount()).toHaveValue('500'));
    expect(unitFields()[0]).toHaveDisplayValue('g');
  });

  it('FM-U-5: units that cannot be read are said and read again on request; the stock unit can be booked all the same',
    async () => {
    let isDown = true;
    const { user, server } = await renderBooking('/bookings/spoilage', { arrange: (_state, fake) => {
      const answer = fake.handlerFor('GET', UNITS_OF_MILK);
      fake.on('GET', UNITS_OF_MILK, (request) => (isDown ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[0] as HTMLElement);
    await user.click(screen.getByRole('checkbox', { name: 'The whole entry' }));
    await said('The units of the product could not be loaded.');
    expect(optionsOf(unitFields()[0] as HTMLElement)).toEqual(['ml']);
    isDown = false;
    await pressButton(user, 'Try again');
    await pageBecomes(() => expect(optionsOf(unitFields()[0] as HTMLElement)).toEqual(['ml', 'Package (pack)']));
    expect(bookingsTo(server, SPOILAGES)).toEqual([]);
  });

  it('FM-U-5: another product cancels the reading, and a late answer changes nothing', async () => {
    const held = holdAnswers('GET', UNITS_OF_MILK);
    const { user, server } =
      await renderBooking('/bookings/consumption', { arrange: (_state, fake) => held.before(fake) });
    await chooseProduct(user, 'Milk');
    await pageBecomes(() => expect(asked(server)).toHaveLength(1));
    expect(optionsOf(unitFields()[0] as HTMLElement)).toEqual(['ml']);
    await chooseAnother(user);
    expect(server.requestsTo('GET', UNITS_OF_MILK)[0]?.signal.aborted).toBe(true);
    await findProduct(user, 'Flour');
    held.open();
    await pageBecomes(() => expect(optionsOf(unitFields()[0] as HTMLElement)).toEqual(['g']));
  });

  it('FM-U-5: what the product proposes for consumption counts only as far as it can be entered', async () => {
    const { user } = await renderBooking('/bookings/consumption', { permissions: UNDOER, arrange: ({ details }) => {
      Object.assign(details[2] ?? {}, { consumeUnit: UNITS.at(-1) });
    } });
    await chooseProduct(user, 'Flour');
    await pageHas(() => screen.queryByRole('button', { name: /^Everything/ }) ?? undefined);
    await pageBecomes(() => expect(optionsOf(unitFields()[0] as HTMLElement)).toEqual(['g']));
    expect(unitFields()[0]).toHaveDisplayValue('g');
  });
});

describe('the stock at a scanned code (FM-QR-2, W19.1)', () => {
  const shown = () => screen.getByText('Milk', { selector: 'strong' })
    .parentElement?.textContent.replace(/\s+/g, ' ').trim();

  it('FM-QR-2: stands beside the product as the server sent it with the code, without a request of its own',
    async () => {
    const { user, server } = await renderBooking('/bookings/purchase');
    await findProduct(user, 'Milk'); // by its name: the answer says nothing of the stock
    expect(shown()).toBe('Milk');
    await chooseAnother(user);
    await scan(user, '4001234567893');
    await pageBecomes(() => expect(shown()).toBe('Milk 1,500 ml (1.4 pack) in stock'));
    expect(server.requestsTo('GET', '/api/v1/stock/products/1')).toEqual([]);
    expect(server.requestsTo('GET', '/api/v1/stock')).toEqual([]);
  });

  it('FM-QR-2: names the states there are; a product without stock has 0', async () => {
    const { user } = await renderBooking('/bookings/opening', { arrange: ({ barcodes, details }) => {
      Object.assign(details[5] ?? (details[5] = {}), { stockTracked: true });
      barcodes.push({ id: 12, productId: 2, code: 'FLOUR-1', content: 500 },
        { id: 13, productId: 5, code: 'SALT-1', content: 500 });
    } });
    await user.type(screen.getByRole('searchbox'), 'FLOUR-1{Enter}');
    await pageBecomes(() => expect(document.body)
      .toHaveTextContent('Flour 1,500 g in stock: 1,250 g without state, 250 g cooked'));
    await chooseAnother(user);
    await user.type(screen.getByRole('searchbox'), 'SALT-1{Enter}');
    await pageBecomes(() => expect(document.body).toHaveTextContent('Salt 0 g in stock'));
  });

  it('FM-QR-2: goes as soon as the stock changes: the answer to the scan is older than that', async () => {
    const { user } = await renderBooking('/bookings/purchase');
    await scan(user, '4001234567893');
    await pageBecomes(() => expect(shown()).toBe('Milk 1,500 ml (1.4 pack) in stock'));
    stockChanged();
    await pageBecomes(() => expect(shown()).toBe('Milk'));
  });

  it('FM-QR-2: is not there without STOCK_READ', async () => {
    const { user } = await renderBooking('/bookings/purchase', { permissions: ['STOCK_BOOK', 'MASTERDATA_READ'] });
    await scan(user, '4001234567893');
    await pageBecomes(() => expect(shown()).toBe('Milk'));
  });
});
