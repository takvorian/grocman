import { screen, waitFor } from '@testing-library/vue';
import { afterEach, describe, expect, it } from 'vitest';
import type { ProductCreateRequest } from '@/api';
import { FEATURES } from '@/app/features/registry';
import { stockChanged, useStockRevision } from '@/shared/booking';
import { openProductCreation } from '@/shared/composables/productCreation';
import { settle } from '@/test/app';
import { callerFeature } from '@/test/creation/callerFeature';
import { appeared, pageBecomes, pageHas, routeIs } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { expectBusyWithFocus, holdAnswers, plain, replace, type User } from '@/test/pageActions';
import {
  code, created, focused, handScanner, MILK, name, open, openWithChocolate, pageShows,
} from '@/test/products/creationPage';
import { problem } from '@/test/masterData/masterDataServer';
import { LOCATIONS_PATH } from '@/test/locations/locationsServer';
import { CHOCOLATE } from '@/test/products/lookupServer';
import {
  ADD, add, amount, answered, bodyOf, BOOKED, booker, BOOKER, dateOf, entry, inEntry, PREVIEW_PATH, save,
} from '@/test/products/stockCreation';
import { button, check, choice, optionsOf, renderProducts, text, WRITER, type ProductPageOptions } from '@/test/products/productPages';
import { STOCK_TRANSACTIONS_PATH, type InitialBooking, type InitialRow } from '@/test/products/initialStock';
import { PRODUCTS_PATH, type ProductsState } from '@/test/products/productsServer';

const scan = handScanner();
afterEach(() => openProductCreation().value?.answer(undefined));

/** The server has proposed a unit for the entry. */
const proposed = (number = 1) => pageHas(() => (inEntry(number, 'Unit', 'combobox') as HTMLSelectElement).value !== '' || undefined);

describe('the first stock of a new product (W05.4, FM-P-6)', () => {
  it('W05.4, FM-P-6: is offered only to a user who may book stock', async () => {
    await open();
    expect(screen.queryByRole('button', { name: ADD })).toBeNull();
    expect(screen.queryByRole('region', { name: 'Initial stock (optional)' })).toBeNull();
  });

  it('W05.4, FM-P-6: without an entry nothing of it is asked or sent, also after one was removed', async () => {
    const { user, server } = await open(booker());
    expect(server.requestsTo('GET', '/api/v1/booking-types')).toEqual([]);
    expect(screen.queryByRole('group', { name: 'Booking of the initial stock' })).toBeNull();
    await user.type(name(), 'Barley');
    await add(user, 1, '5');
    await user.click(button('Remove stock entry 1'));
    await focused(() => button(ADD));
    await user.click(button('Save & next'));
    await pageShows('“Barley” has been created.');
    const body = await bodyOf(server);
    expect(body).not.toHaveProperty('initialStock');
    expect(body).not.toHaveProperty('initialStockBooking');
  });

  it('W05.4, FM-P-6: books several entries with the product as a stocktaking, with the key the server provides', async () => {
    const { user, server, state } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await add(user, 2, '1.5');
    await proposed(2);
    await user.selectOptions(inEntry(2, 'Unit', 'combobox'), 'Kilogram (kg)');
    await user.selectOptions(inEntry(2, 'Location', 'combobox'), 'Pantry');
    await user.type(inEntry(2, 'Note on this stock entry'), 'Open bag');
    await user.click(inEntry(2, 'Already opened', 'checkbox'));
    await pageHas(() => optionsOf('Key').includes('Initial stock') || undefined);
    await pageBecomes(() => expect(choice('Key')).toHaveDisplayValue('Initial stock'));
    expect(choice('Key')).toHaveAccessibleDescription('Proposed');
    expect(optionsOf('Key')[0]).toBe('“Initial stock” (by itself)');
    await save(user);
    await pageShows(`${BOOKED}500 g Barley, 1.5 kg Barley`);
    expect(await bodyOf(server)).toMatchObject({
      initialStock: [{ amount: 500, unit: '1', locationId: 1 }, { amount: 1.5, locationId: 3, opened: true, note: 'Open bag' }],
      initialStockBooking: { type: 'INVENTORY', keyId: 44, useDefaults: false },
    });
    expect(state.stock.slice(-2).map((stored) => stored.amount)).toEqual([500, 1500]);
    expect(state.initialBookings).toMatchObject([{ type: 'INVENTORY', key: 'Initial stock' }]);
    await focused(code);
    expect(screen.queryByRole('group', { name: 'Stock entry 1' })).toBeNull();
  });

  it('W05.4, FM-P-6, FM-PR-2: as a purchase with price, store and a key of its own; a key belongs to its type', async () => {
    const { user, server, state } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await pageHas(() => optionsOf('Key').includes('Count correction') || undefined);
    await user.selectOptions(choice('Key'), 'Count correction');
    expect(inEntry(1, 'Price of the whole amount (EUR)')).toHaveAccessibleDescription(/only when it is booked as a purchase/);
    await user.selectOptions(choice('Book as'), 'Purchase (just bought)');
    await pageBecomes(() => expect(choice('Key')).toHaveDisplayValue('Initial purchase'));
    expect(optionsOf('Key')).not.toContain('Count correction');
    await user.selectOptions(choice('Key'), 'Gift');
    await user.type(inEntry(1, 'Price of the whole amount (EUR)'), '2.49');
    await save(user);
    await pageShows(BOOKED);
    expect(await bodyOf(server)).toMatchObject({ initialStock: [{ price: 2.49 }],
      initialStockBooking: { type: 'PURCHASE', keyId: 12 } });
    expect(state.initialBookings).toMatchObject([{ type: 'PURCHASE', key: 'Gift' }]);
  });

  it('W05.4: unit and location follow the product until they are changed', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1);
    await proposed();
    expect(inEntry(1, 'Unit', 'combobox')).toHaveDisplayValue('Gram (g)');
    expect(inEntry(1, 'Unit', 'combobox')).toHaveAccessibleDescription('Proposed');
    expect(inEntry(1, 'Location', 'combobox')).toHaveDisplayValue('Fridge');
    await user.selectOptions(choice('Default location'), 'Pantry');
    await user.selectOptions(choice('Purchase unit'), 'Kilogram');
    await waitFor(() => expect(inEntry(1, 'Unit', 'combobox')).toHaveDisplayValue('Kilogram (kg)'));
    expect(inEntry(1, 'Location', 'combobox')).toHaveDisplayValue('Pantry');
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Freezer');
    const asked = server.requestsTo('POST', PREVIEW_PATH).length;
    await user.selectOptions(choice('Default location'), 'Fridge');
    await waitFor(() => expect(server.requestsTo('POST', PREVIEW_PATH).length).toBeGreaterThan(asked));
    await settle();
    expect(inEntry(1, 'Location', 'combobox')).toHaveDisplayValue('Freezer');
  });

  it('W05.4, FM-BK-7, D66: every proposal is shown before it is booked, and one that is emptied is booked empty', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await user.click(button('Show all fields'));
    await user.type(text('Days after the purchase'), '10');
    await add(user, 1, '1');
    await pageBecomes(() => expect(dateOf(1, 'Due date')).not.toHaveValue(''));
    expect(dateOf(1, 'Due date')).toHaveAccessibleDescription('Proposed');
    const dueDate = (dateOf(1, 'Due date') as HTMLInputElement).value;
    const purchasedOn = (dateOf(1, 'Purchase date') as HTMLInputElement).value;
    expect(Date.parse(dueDate) - Date.parse(purchasedOn)).toBe(10 * 86_400_000);
    await user.clear(dateOf(1, 'Purchase date'));
    await user.clear(dateOf(1, 'Due date'));
    await user.type(dateOf(1, 'Due date'), '2027-05-01');
    await save(user);
    await pageShows(BOOKED);
    const body = await bodyOf(server);
    expect(body.initialStockBooking).toMatchObject({ useDefaults: false });
    expect(body.initialStock).toEqual([{ amount: 1, unit: '1', locationId: 1, dueDate: '2027-05-01' }]);
  });

  it('W05.4, FM-P-4: the entry names the barcode of its package, unless it is of no package', async () => {
    const { user, server, state } = await openWithChocolate(booker());
    await add(user, 1, '2');
    await add(user, 2, '3');
    await user.click(inEntry(2, `Of the package with the barcode ${CHOCOLATE}`, 'checkbox'));
    await save(user);
    await pageShows(BOOKED);
    const { initialStock } = await bodyOf(server);
    expect(initialStock?.map(({ barcode }) => barcode)).toEqual([CHOCOLATE, undefined]);
    expect(state.stock.slice(-2).map(({ barcodeId }) => barcodeId !== undefined)).toEqual([true, false]);
  });
});

describe('what the page shows is what is booked (W05.4, D66)', () => {
  const NOTHING = 'This time nothing was saved';

  it('D66: a press before the proposals are there saves nothing, names what they changed, and the next one books it', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await user.click(button('Save & next'));
    await pageShows(`${NOTHING}: the proposals for the initial stock have been adapted to your input.`);
    await pageShows('Changed: Unit, Location, Purchase date, Key.');
    expect(created(server)).toEqual([]);
    await save(user);
    await pageShows(BOOKED);
    expect(plain(document.body.textContent)).not.toContain(NOTHING);
    expect((await bodyOf(server)).initialStock).toMatchObject([{ amount: 500, unit: '1', locationId: 1 }]);
  });

  it('D66: that an entry counts as opened today must have been on the page', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await answered();
    await user.click(inEntry(1, 'Already opened', 'checkbox'));
    await user.click(button('Save & next'));
    await pageShows(`${NOTHING}: the initial stock would be booked with more than what you have entered.`);
    expect(entry(1).getByText(/^Opened on /)).toBeInTheDocument();
    expect(created(server)).toEqual([]);
    await save(user);
    await pageShows(BOOKED);
  });

  it('D66: a preview that cannot be asked is said once; then what is shown is booked, and nothing that is not', async () => {
    let isDown = true;
    const { user, server } = await open(booker({ arrange: (_state, fake) => {
      const answer = fake.handlerFor('POST', PREVIEW_PATH);
      fake.on('POST', PREVIEW_PATH, (request) => (isDown ? problem(503, 'INTERNAL_ERROR') : answer(request)));
    } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await user.click(button('Save & next'));
    await pageShows(`${NOTHING}: whether the proposals for the initial stock fit your input could not be checked.`);
    await user.click(button('Save & next'));
    await waitFor(() => expect(inEntry(1, 'Unit', 'combobox')).toBeInvalid());
    expect(inEntry(1, 'Location', 'combobox')).toBeInvalid();
    expect(created(server)).toEqual([]);
    await user.selectOptions(inEntry(1, 'Unit', 'combobox'), 'Gram (g)');
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Pantry');
    await user.click(button('Save & next'));
    await pageShows(NOTHING);
    await user.click(button('Save & next'));
    await pageShows(BOOKED);
    expect((await bodyOf(server)).initialStock).toEqual([{ amount: 500, unit: '1', locationId: 3 }]);
    isDown = false;
  });

  it('W05.4: until the product is complete the section says what is missing, and asks nothing', async () => {
    const { user, server } = await open(booker());
    await add(user, 1, '500');
    await pageShows('are proposed as soon as these entries of the product are complete: Name.');
    expect(optionsOf('Unit')).toEqual(expect.arrayContaining(['Gram (g)']));
    expect(server.requestsTo('POST', PREVIEW_PATH)).toEqual([]);
    await user.type(name(), 'Barley');
    await answered();
    expect(plain(document.body.textContent)).not.toContain('are proposed as soon as');
  });

  it('W05.4, FM-U-4, FM-U-5: only units that convert are offered; those of a package belong to its barcode', async () => {
    const { user } = await openWithChocolate(booker());
    await user.selectOptions(choice('Purchase unit'), 'Package');
    await add(user, 1, '2');
    await answered();
    const units = (number: number) => [...(inEntry(number, 'Unit', 'combobox') as HTMLSelectElement).options].map(({ text: label }) => plain(label));
    expect(units(1)).toContain('Package (pkg)');
    await user.click(inEntry(1, `Of the package with the barcode ${CHOCOLATE}`, 'checkbox'));
    await pageShows('There is no conversion from Package'); // 2 packages do not silently turn into 2 g
    expect(inEntry(1, 'Unit', 'combobox')).toHaveDisplayValue('Package (pkg)');
    await user.selectOptions(inEntry(1, 'Unit', 'combobox'), 'Gram (g)');
    await answered();
    expect(units(1)).toEqual(['Gram (g)', 'Kilogram (kg)']);
  });
});

describe('the key of the first stock (FM-K, FM-P-6)', () => {
  const inventoryKey = (state: ProductsState) => state.keys.keys.find(({ id }) => id === 44)!;
  it.each<[string, (state: ProductsState) => void, string]>([
    ['deactivated', (state) => void (inventoryKey(state).active = false),
      'The key “Initial stock” meant for the initial stock is deactivated.'],
    ['deleted', (state) => void state.keys.keys.splice(state.keys.keys.indexOf(inventoryKey(state)), 1),
      'The key meant for the initial stock was deleted.'],
    ['of another kind of booking', ({ keys }) => {
      Object.assign(keys.types.find(({ bookingTypes }) => bookingTypes.includes('INVENTORY')) ?? {}, { bookingTypes: [] });
      const spoilage = keys.types.find(({ bookingTypes }) => bookingTypes.includes('SPOIL'))!;
      spoilage.bookingTypes = [...spoilage.bookingTypes, 'INVENTORY'];
      keys.keys.forEach((key) => Object.assign(key, { isDefault: false }));
    }, 'The key “Initial stock” meant for the initial stock does not belong to this kind of booking any more.'],
  ])('FM-K: %s: the page says why there is none by itself, and demands one', async (_what, arrange, reason) => {
    const { user, server } = await open(booker({ arrange }));
    await user.type(name(), 'Barley');
    await add(user, 1, '1');
    await pageBecomes(() => expect(choice('Key')).toHaveAccessibleDescription(
      `${reason} Please choose another key; this booking needs one.`));
    expect(choice('Key')).toHaveValue('');
    await save(user);
    await waitFor(() => expect(choice('Key')).toBeInvalid());
    expect(created(server)).toEqual([]);
    await user.selectOptions(choice('Key'), optionsOf('Key').at(-1)!);
    await save(user);
    await pageShows(BOOKED);
  });
});

describe('the confirmation of the first stock (W00.8, W05.5)', () => {
  it('W00.8: names what the server booked and can undo it', async () => {
    const { user, state } = await open(booker({ permissions: [...BOOKER, 'STOCK_REVERSE'] }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await save(user);
    await pageShows(`${BOOKED}500 g Barley`);
    await user.click(await pageHas(() => screen.queryByRole('button', { name: /^Undo/ }) ?? undefined));
    await pageBecomes(() => expect(state.initialBookings.map(({ type }) => type)).toEqual(['INVENTORY', 'REVERSAL']));
    expect(state.products.some((product) => product.name === 'Barley')).toBe(true);
  });

  it('Q-SEC-7: who may read neither stock nor journal gets the name of the product, and can undo it all the same', async () => {
    const { user, server, state } = await open({ permissions: [...WRITER, 'STOCK_BOOK', 'STOCK_REVERSE'] });
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await save(user);
    await pageShows(`${BOOKED}Barley`);
    expect(server.requests.filter(({ url }) => url.includes(STOCK_TRANSACTIONS_PATH))).toEqual([]);
    await user.click(await pageHas(() => screen.queryByRole('button', { name: /^Undo/ }) ?? undefined));
    await pageBecomes(() => expect(state.initialBookings.map(({ type }) => type)).toEqual(['INVENTORY', 'REVERSAL']));
  });

  it('W00.8, Q-SEC-7: who may not reverse gets no "undo"', async () => {
    const { user } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await save(user);
    await pageShows(`${BOOKED}500 g Barley`);
    expect(screen.queryByRole('button', { name: /^Undo/ })).toBeNull();
  });
});

describe('refusals of the first stock (W05.4, FM-P-6)', () => {
  it('W05.4: an entry without amount is not sent; the focus goes there', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1);
    await user.click(button('Save & next'));
    await focused(() => amount(1));
    expect(amount(1)).toBeInvalid();
    expect(created(server)).toEqual([]);
  });

  it('FM-P-6: both stages of refusals land at their fields, and nothing is created meanwhile', async () => {
    const { user, state } = await open(booker());
    const before = state.products.length;
    await user.type(name(), 'Rice');
    await add(user, 1, '1');
    await add(user, 2, '1');
    await proposed(2);
    await user.selectOptions(inEntry(2, 'Unit', 'combobox'), 'Kilogram (kg)');
    await user.clear(dateOf(1, 'Purchase date'));
    await user.type(dateOf(1, 'Purchase date'), '2999-12-31');
    await user.click(button('Save & next'));
    await waitFor(() => expect(dateOf(1, 'Purchase date')).toBeInvalid());
    expect(inEntry(2, 'Unit', 'combobox')).toBeValid();
    await user.clear(dateOf(1, 'Purchase date'));
    await user.type(dateOf(1, 'Purchase date'), '2026-12-01');
    await replace(user, name(), 'Barley');
    state.locations.units.conversions.splice(0); // nothing leads from kilograms any more
    await user.click(button('Save & next'));
    await waitFor(() => expect(inEntry(2, 'Unit', 'combobox')).toBeInvalid());
    await focused(() => inEntry(2, 'Unit', 'combobox'));
    expect(state.products).toHaveLength(before);
    await user.click(button('Remove stock entry 1'));
    expect(inEntry(1, 'Unit', 'combobox')).toBeInvalid();
    await focused(() => amount(1));
  });

  it('FM-P-6, FM-L-3: stock that is not freezable needs the confirmation before it is sent', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await user.click(button('Show all fields'));
    if ((check('Can be frozen') as HTMLInputElement).checked) {
      await user.click(check('Can be frozen'));
    }
    await add(user, 1, '1');
    expect(entry(1).queryByRole('checkbox', { name: 'Freeze it anyway' })).toBeNull();
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Freezer');
    const confirmation = await entry(1).findByRole('checkbox', { name: 'Freeze it anyway' });
    await save(user);
    await focused(() => confirmation);
    expect(created(server)).toEqual([]);
    await user.click(confirmation);
    await save(user);
    await pageShows(BOOKED);
    expect(await bodyOf(server)).toMatchObject({ initialStock: [{ confirmNotFreezable: true }] });
  });

  it('FM-P-6, D35: the due date of an entry is not sent while the product never expires, and comes back with its field', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '1');
    await user.type(dateOf(1, 'Due date'), '2027-05-01');
    await user.click(check('Never expires'));
    expect(entry(1).queryByLabelText('Due date')).toBeNull();
    await user.click(check('Never expires'));
    expect(dateOf(1, 'Due date')).toHaveValue('2027-05-01');
    await user.click(check('Never expires'));
    await save(user);
    await pageShows(BOOKED);
    expect((await bodyOf(server)).initialStock?.[0]).not.toHaveProperty('dueDate');
  });

  it('FM-P-6: a location deactivated meanwhile is refused at its field; the list is read again, and the form refuses it itself', async () => {
    const { user, server, state } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '1');
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Pantry');
    await answered();
    const reads = server.requestsTo('GET', LOCATIONS_PATH).length;
    Object.assign(state.locations.locations[2]!, { active: false });
    await save(user);
    await waitFor(() => expect(inEntry(1, 'Location', 'combobox')).toBeInvalid());
    await waitFor(() => expect(inEntry(1, 'Location', 'combobox')).toHaveDisplayValue('Pantry (inactive)'));
    expect(server.requestsTo('GET', LOCATIONS_PATH)).toHaveLength(reads + 1);
    await save(user);
    await settle();
    expect(created(server)).toHaveLength(1);
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Fridge');
    await save(user);
    await pageShows(BOOKED);
  });

  it('FM-P-6: a key type without a usable key is refused at the key', async () => {
    const { user } = await open(booker({ arrange: (state) => {
      state.keys.keys.filter(({ id }) => [13, 44].includes(id)).forEach((key) => Object.assign(key, { active: false }));
    } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '1');
    await pageHas(() => optionsOf('Key').includes('Count correction') || undefined);
    await save(user);
    await waitFor(() => expect(choice('Key')).toBeInvalid());
    await focused(() => choice('Key'));
    await user.selectOptions(choice('Key'), 'Count correction');
    await save(user);
    await pageShows(BOOKED);
  });

  it('FM-P-6: a product without stock takes none: said at once, entries can be removed only', async () => {
    const { user } = await open(booker());
    await add(user, 1, '1');
    await user.click(button('Show all fields'));
    await user.click(check('Track stock'));
    await pageShows('No stock is tracked for this product');
    expect(screen.queryByRole('button', { name: ADD })).toBeNull();
    await user.click(button('Go to “Track stock”'));
    expect(check('Track stock')).toHaveFocus();
    await user.click(button('Remove stock entry 1'));
    await settle();
    expect(document.body).not.toHaveFocus();
  });
});

describe('a product that cannot take stock (W05.4, FM-P-6)', () => {
  it('FM-P-6: an inactive product takes none: said at once, nothing is sent until it is active or the entries are gone',
    async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '1');
    await user.click(button('Show all fields'));
    await user.click(check('Active'));
    await pageShows('An inactive product takes no stock.');
    expect(screen.queryByRole('button', { name: ADD })).toBeNull();
    await user.click(button('Go to “Active”'));
    expect(check('Active')).toHaveFocus();
    await user.keyboard(' ');
    await pageHas(() => screen.queryByRole('button', { name: ADD }) ?? undefined);
    expect(screen.queryByText(/An inactive product takes no stock/)).toBeNull();
    await save(user);
    await pageShows(BOOKED);
    expect(await bodyOf(server)).toMatchObject({ active: true, initialStock: [{ amount: 1 }] });
  });
});

describe('a creation with stock whose answer is lost (W05.5, FM-P-6)', () => {
  /** The answer of the creation gets lost after the server did `stored` of it. */
  function losing(server: FakeServer, afterwards: () => void = () => undefined): void {
    const answer = server.handlerFor('POST', PRODUCTS_PATH);
    server.on('POST', PRODUCTS_PATH, async (request) => {
      await answer(request);
      afterwards();
      throw new TypeError('no connection');
    });
  }
  async function saveBarley(options: ProductPageOptions) {
    const app = await open(booker(options));
    await app.user.type(name(), 'Barley');
    await add(app.user, 1, '500');
    await save(app.user);
    return app;
  }

  it('W05.5: it was booked with the product: said so, and nothing is sent twice', async () => {
    const { server, state } = await saveBarley({ before: (fake) => losing(fake) });
    await pageShows(BOOKED);
    expect(created(server)).toHaveLength(1);
    expect(state.initialBookings).toHaveLength(1);
  });

  it('W05.5, FM-P-6: stock used up, moved or changed before the page looked was booked all the same', async () => {
    await saveBarley({ arrange: (state, server) => losing(server, () =>
      Object.assign(state.stock.at(-1) ?? {}, { amount: 0, locationId: 2, closed: true })) });
    await pageShows(BOOKED);
  });

  it('W05.5: a product without any booking certainly has none', async () => {
    await saveBarley({ arrange: (state, server) => losing(server, () => {
      state.stock.splice(0);
      state.initialBookings.splice(0);
    }) });
    await pageShows('“Barley” has been created, but no initial stock was booked with it.');
    expect(plain(document.body.textContent)).not.toContain(BOOKED);
  });

  const NOT_KNOWN = 'it is not known whether the initial stock you entered was booked';
  async function nobodyKnows(): Promise<void> {
    await pageShows(NOT_KNOWN);
    expect(plain(document.body.textContent)).not.toContain(BOOKED);
  }
  /** A product of the same name and values, with stock of its own, is there when the creation arrives: refused, and the refusal gets lost. */
  function takenBefore(server: FakeServer, state: ProductsState, stock: object, booking: Partial<InitialBooking>): void {
    const post = server.handlerFor('POST', PRODUCTS_PATH);
    server.on('POST', PRODUCTS_PATH, async (request) => {
      const body = await request.clone().json() as ProductCreateRequest;
      const initialStock = body.initialStock?.map((line) => ({ ...line, ...stock }));
      expect((await post(new Request(request.url, { method: 'POST', body: JSON.stringify({ ...body, initialStock }) }))).status).toBe(201);
      Object.assign(state.initialBookings.at(-1) ?? {}, booking);
      expect((await post(request)).status).toBe(409);
      throw new TypeError('no connection');
    });
  }
  const minutesAgo = (minutes: number): string => new Date(Date.now() - minutes * 60_000).toISOString();

  it('W05.5, FM-P-6: a product the same user created with other stock, found after a refusal that got lost: never "booked"', async () => {
    const { state } = await saveBarley({ arrange: (products, server) => takenBefore(server, products, { amount: 3 }, {}) });
    await nobodyKnows();
    expect(state.initialBookings).toHaveLength(1);
  });

  it('W05.5, FM-P-6: the very same stock, booked clearly before the press, is not that of this request', async () => {
    await saveBarley({ arrange: (state, server) => takenBefore(server, state, {}, { createdAt: minutesAgo(6) }) });
    await nobodyKnows();
  });

  it('W05.5, D52: the clocks of browser and server may differ as much as bookings allow', async () => {
    await saveBarley({ arrange: (state, server) => losing(server, () =>
      Object.assign(state.initialBookings.at(-1) ?? {}, { createdAt: minutesAgo(4) })) });
    await pageShows(BOOKED);
  });

  it('W05.5, FM-P-6: somebody else\'s product, and no right to see stock or journal: not known, and somebody else has to look', async () => {
    await saveBarley({ permissions: [...WRITER, 'STOCK_BOOK'],
      arrange: (state, server) => takenBefore(server, state, { amount: 3 }, { userId: 99 }) });
    await nobodyKnows();
    await pageShows('Please have the stock checked by someone who may see it');
  });

  it('W05.5: without the right to read the journal nobody knows', async () => {
    await saveBarley({ permissions: [...WRITER, 'STOCK_BOOK'], before: (fake) => losing(fake) });
    await nobodyKnows();
    await pageShows('Please have the stock checked by someone who may see it');
  });

  it('W05.5, D74: an equal product that is older than the press: nobody knows, which is said with the product, and nothing is sent again', async () => {
    const { user, state: products } = await saveBarley({ arrange: (state, server) => {
      takenBefore(server, state, {}, {});
      const post = server.handlerFor('POST', PRODUCTS_PATH);
      server.on('POST', PRODUCTS_PATH, async (request) => {
        try {
          return await post(request);
        } finally {
          state.createdAt[state.products.at(-1)!.id] = minutesAgo(6);
        }
      });
    } });
    const uncertain = async () => {
      await pageShows('“Barley” is there with everything you entered, but it is not known whether your attempt to save created it.');
      expect(plain(document.body.textContent)).not.toMatch(/“Barley” has been created|Initial stock booked|is already used/);
    };
    await uncertain();
    expect(screen.getByRole('link', { name: 'Go to “Barley”' })).toHaveAttribute('href', '/products/100');
    await user.click(button('Save & next')); // the name is taken, perhaps by the product of this very page
    await pageBecomes(() => expect(button('Save & next')).not.toHaveAttribute('aria-busy'));
    await settle();
    await uncertain();
    await user.click(button('Save & next')); // it stays unknown, however often it is tried
    await pageBecomes(() => expect(button('Save & next')).not.toHaveAttribute('aria-busy'));
    await settle();
    await uncertain();
    expect(products.products.filter((product) => product.name === 'Barley')).toHaveLength(1);
    const changed = '“Barley” is there as you had entered it for an earlier attempt to save, but it is not known whether that attempt created it. '
      + 'What you have changed since then is not in it and has not been saved.';
    await user.type(text('Description'), 'Pearled');
    await pageShows(changed);
    await user.click(button('Save & next'));
    await pageBecomes(() => expect(button('Save & next')).not.toHaveAttribute('aria-busy'));
    await settle();
    await pageShows(changed);
    expect(plain(document.body.textContent)).not.toMatch(/with everything you entered|is already used/);
    await user.clear(text('Description'));
    await uncertain();
    await user.click(button('Discard the input and go on'));
    await pageBecomes(() => expect(name()).toHaveValue(''));
    expect(plain(document.body.textContent)).not.toContain('“Barley” has been created');
  });

  it('W05.5: a journal that cannot be read now proves nothing', async () => {
    await saveBarley({ arrange: (state, server) => {
      takenBefore(server, state, { amount: 3 }, {});
      server.on('GET', STOCK_TRANSACTIONS_PATH, () => problem(503, 'INTERNAL_ERROR'));
    } });
    await nobodyKnows();
    await pageShows('Please check the stock before you book anything.');
  });

  it('W05.5: who may read the journal but not the stock is told by it, too', async () => {
    await saveBarley({ permissions: [...WRITER, 'STOCK_BOOK', 'JOURNAL_READ'], before: (fake) => losing(fake) });
    await pageShows(BOOKED);
  });

  it('W05.5, FM-BK-18: a later booking of the product does not hide the one it began with', async () => {
    await saveBarley({ arrange: (state, server) => losing(server, () => {
      const [first] = state.initialBookings.slice(-1) as [InitialBooking];
      state.initialBookings.push({ ...first, type: 'CONSUME', createdAt: new Date(Date.parse(first.createdAt) + 1000).toISOString() });
    }) });
    await pageShows(BOOKED);
  });

  /** Two entries with everything a row of the journal holds. */
  async function saveTwoEntries(change: (booking: InitialBooking) => void) {
    const { user } = await open(booker({ arrange: (state, server) => losing(server, () => change(state.initialBookings.at(-1) as InitialBooking)) }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await add(user, 2, '1.5');
    await user.selectOptions(choice('Book as'), 'Purchase (just bought)');
    await pageHas(() => optionsOf('Key').includes('Initial purchase') || undefined);
    await user.selectOptions(choice('Key'), 'Initial purchase');
    await proposed(2);
    await user.selectOptions(inEntry(2, 'Unit', 'combobox'), 'Kilogram (kg)');
    await user.selectOptions(inEntry(2, 'Location', 'combobox'), 'Pantry');
    await user.type(inEntry(2, 'Price of the whole amount (EUR)'), '2.5');
    await user.type(dateOf(2, 'Due date'), '2027-03-01');
    await user.type(dateOf(2, 'Chill from'), '2027-02-01');
    await user.click(inEntry(2, 'Already opened', 'checkbox'));
    await user.type(text('Note'), 'Counted');
    await save(user);
  }

  it('W05.5, FM-P-6: the journal shows every entry as it was sent: booked', async () => {
    await saveTwoEntries(() => undefined);
    await pageShows(BOOKED);
  });

  const second = (row: Partial<InitialRow>) => ({ rows }: InitialBooking): void => void Object.assign(rows[1] ?? {}, row);
  it.each<[string, (booking: InitialBooking) => void]>([
    ['another user', (booking) => void (booking.userId = 99)],
    ['another kind of booking', (booking) => void (booking.type = 'INVENTORY')],
    ['another key', (booking) => void (booking.keyId = 44)],
    ['another note', (booking) => void (booking.note = 'Found')],
    ['more entries', ({ rows }) => void rows.push(...rows.slice(1))],
    ['fewer entries', ({ rows }) => void rows.pop()],
    ['another amount', second({ enteredAmount: 2 })],
    ['another unit', second({ unitId: 1 })],
    ['another location', second({ locationId: 1 })],
    ['another price', second({ price: 3 })],
    ['another due date', second({ dueDate: '2027-04-01' })],
    ['another "chill from"', second({ chillFrom: '2027-02-02' })],
    ['an entry that is not open', second({ opened: false })],
  ])('W05.5: stock that differs is never called booked: %s', async (_what, change) => {
    await saveTwoEntries(change);
    await nobodyKnows();
  });

  it.each<[string, (user: User) => Promise<void>]>([
    ['the amount', async (user) => await replace(user, amount(1), '7')],
    ['the note of the entry, which the journal does not show', async (user) => await user.type(inEntry(1, 'Note on this stock entry'), 'Open bag')],
  ])('W05.5: two unanswered attempts that differ in %s: it is not known which of them was booked', async (_what, change) => {
    const attempts: Request[] = [];
    const { user } = await saveBarley({ before: (server) => {
      const post = server.handlerFor('POST', PRODUCTS_PATH);
      server.on('POST', PRODUCTS_PATH, async (request) => {
        attempts.push(request.clone());
        if (attempts.length === 2) { // the first one arrives only now
          await post(attempts[0] as Request);
        }
        throw new TypeError('no connection');
      });
    } });
    await pageBecomes(() => expect(document.getElementById('product-status')).toHaveTextContent('The server cannot be reached.'));
    await change(user);
    await save(user);
    await nobodyKnows();
  });

  it('W05.5: the stock of an earlier attempt is said with its product, and not booked again', async () => {
    let isDown = true;
    const { user, state } = await saveBarley({ before: (server) => {
      const [post, list] = [server.handlerFor('POST', PRODUCTS_PATH), server.handlerFor('GET', PRODUCTS_PATH)];
      server.on('POST', PRODUCTS_PATH, async (request) => {
        const answer = await post(request);
        if (isDown) {
          throw new TypeError('no connection');
        }
        return answer;
      });
      server.on('GET', PRODUCTS_PATH, (request) => {
        if (isDown) {
          throw new TypeError('no connection');
        }
        return list(request);
      });
    } });
    await pageBecomes(() => expect(document.getElementById('product-status')).toHaveTextContent('The server cannot be reached.'));
    isDown = false;
    await user.type(text('Description'), 'Pearled');
    await user.click(button('Save & next'));
    await pageShows('“Barley” has already been created by your earlier attempt to save.');
    await pageShows('The initial stock sent with it has been booked.');
    expect(state.initialBookings).toHaveLength(1);
    expect(amount(1)).toHaveValue('500');
  });
});

describe('keyboard, scanner and dialog in the first stock (W05.4, W05.6, Q-UX-1)', () => {
  it('Q-UX-1: with the keyboard only; Enter never saves', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    button(ADD).focus();
    await user.keyboard('{Enter}');
    await focused(() => amount(1));
    await user.keyboard('5{Enter}');
    await settle();
    expect(created(server)).toEqual([]);
    expect(amount(1)).toHaveValue('5');
    await user.tab();
    expect(inEntry(1, 'Unit', 'combobox')).toHaveFocus();
    await answered();
    button('Save & next').focus();
    await user.keyboard('{Enter}');
    await pageShows(BOOKED);
  });

  it('W05.1, W05.4: a scan in an amount waits, gives the amount back and presses nothing', async () => {
    const { user, server } = await open(booker());
    await add(user, 1, '5');
    await scan(user, CHOCOLATE);
    await pageShows(`Scanned: ${CHOCOLATE}.`);
    expect(amount(1)).toHaveValue('5');
    button('Remove stock entry 1').focus();
    await scan(user, MILK);
    await pageShows(`Scanned: ${CHOCOLATE}, ${MILK}.`);
    expect(amount(1)).toHaveValue('5');
    expect(code()).toHaveValue('');
    expect(created(server)).toEqual([]);
  });

  it('Q-UX-1: while it is being saved, entries are neither added nor removed', async () => {
    const held = holdAnswers('POST', PRODUCTS_PATH);
    const { user } = await open(booker({ before: held.before }));
    await user.type(name(), 'Barley');
    await add(user, 1, '1');
    await save(user);
    await waitFor(() => expectBusyWithFocus(button('Save & next')));
    await user.click(button('Remove stock entry 1'));
    await user.click(button(ADD));
    expect(screen.queryByRole('group', { name: 'Stock entry 2' })).toBeNull();
    expect(amount(1)).toHaveValue('1');
    held.open();
    await pageShows(BOOKED);
  });

  it('W05.6: also in the dialog above another page', async () => {
    const revision = useStockRevision();
    const before = revision.value;
    const { user, state, router } = await renderProducts('/caller', booker({ features: [...FEATURES, callerFeature] }));
    await appeared('#caller-note');
    await user.type(text('Note'), 'Barley');
    await user.click(button('New product'));
    await appeared('[role="dialog"] .product-creation');
    await pageHas(() => optionsOf('Stock unit').includes('Gram') || undefined);
    await settle();
    await user.selectOptions(choice('Stock unit'), 'Gram');
    await add(user, 1, '500');
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Pantry');
    await save(user, 'Save');
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(router.currentRoute.value.path).toBe('/caller');
    await pageShows(BOOKED);
    expect(state.initialBookings).toHaveLength(1);
    expect(revision.value, 'pages that show stock read it again').toBe(before + 1);
    expect(button('New product')).toHaveFocus();
  });

  it('W05.4, W05.5: "Save" opens the product and says there that the stock is booked', async () => {
    const { user, router, server } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await answered();
    const asked = server.requestsTo('POST', PREVIEW_PATH).length;
    await save(user, 'Save');
    await routeIs(router, ({ path }) => expect(path).toBe('/products/100'));
    await pageShows(BOOKED);
    expect(server.requestsTo('POST', PREVIEW_PATH), 'the booking changed the stock, but Barley is no new product now').toHaveLength(asked);
  });

  it('W05.4, FM-P-6, D45: a preview answered after the product was created says nothing about it, whatever the server refuses then', async () => {
    let isCreated = false;
    let isHeld = false;
    const refused: number[] = [];
    let openPreview: () => void = () => undefined;
    let openCreation: () => void = () => undefined;
    const [preview, creation] = [new Promise<void>((done) => (openPreview = done)), new Promise<void>((done) => (openCreation = done))];
    const { user, server } = await open(booker({ before: (fake) => {
      const [previewed, create] = [fake.handlerFor('POST', PREVIEW_PATH), fake.handlerFor('POST', PRODUCTS_PATH)];
      fake.on('POST', PREVIEW_PATH, async (request) => {
        if (isHeld) {
          await preview;
        }
        const answer = await previewed(request);
        refused.push(...(answer.status === 409 ? [answer.status] : []));
        return answer;
      });
      fake.on('POST', PRODUCTS_PATH, async (request) => {
        const answer = await create(request);
        isCreated = true;
        await creation;
        return answer;
      });
    } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await answered();
    isHeld = true;
    const asked = server.requestsTo('POST', PREVIEW_PATH).length;
    stockChanged(); // the server is asked again about what the page already shows
    await pageBecomes(() => expect(server.requestsTo('POST', PREVIEW_PATH)).toHaveLength(asked + 1));
    await user.click(button('Save & next'));
    await pageBecomes(() => expect(isCreated, 'the creation waits for no preview').toBe(true));
    openPreview();
    await pageBecomes(() => expect(refused).toEqual([409]));
    await settle();
    expect(name()).not.toHaveAttribute('aria-invalid', 'true');
    expect(screen.queryByText(/is already used/)).toBeNull();
    stockChanged();
    await settle();
    expect(server.requestsTo('POST', PREVIEW_PATH), 'nothing more is asked about a product being created').toHaveLength(asked + 1);
    openCreation();
    await pageShows(`${BOOKED}500 g Barley`);
    expect(screen.queryByText(/is already used/)).toBeNull();
    expect(created(server)).toHaveLength(1);
  });

  it('W05.5, FM-P-6: after a refusal the server is asked again', async () => {
    const { user, server } = await open(booker({ before: (fake) => {
      const create = fake.handlerFor('POST', PRODUCTS_PATH);
      let count = 0;
      fake.on('POST', PRODUCTS_PATH, (request) => ((count += 1) === 1
        ? problem(409, 'CONCURRENT_MODIFICATION') : create(request)));
    } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await save(user);
    await pageBecomes(() => expect(created(server)).toHaveLength(1));
    await settle();
    const asked = server.requestsTo('POST', PREVIEW_PATH).length;
    stockChanged();
    await pageBecomes(() => expect(server.requestsTo('POST', PREVIEW_PATH)).toHaveLength(asked + 1));
    await save(user);
    await pageShows(`${BOOKED}500 g Barley`);
  });
});
