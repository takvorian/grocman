import { screen, waitFor, within } from '@testing-library/vue';
import { afterEach, describe, expect, it } from 'vitest';
import type { Permission, ProductCreateRequest } from '@/api';
import { FEATURES } from '@/app/features/registry';
import { useStockRevision } from '@/shared/booking';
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
import { button, check, choice, optionsOf, renderProducts, text, WRITER, type ProductPageOptions } from '@/test/products/productPages';
import { STOCK_TRANSACTIONS_PATH, type InitialBooking, type InitialRow } from '@/test/products/initialStock';
import { PRODUCTS_PATH, type ProductsState } from '@/test/products/productsServer';

const BOOKER: Permission[] = [...WRITER, 'STOCK_READ', 'STOCK_BOOK'];
const scan = handScanner();
afterEach(() => openProductCreation().value?.answer(undefined));

const booker = (options: ProductPageOptions = {}): ProductPageOptions => ({ permissions: BOOKER, ...options });
const entry = (number: number) => within(screen.getByRole('group', { name: `Stock entry ${number}` }));
const amount = (number: number) => entry(number).getByRole('textbox', { name: 'Amount' });
const inEntry = (number: number, label: string, role = 'textbox') => entry(number).getByRole(role, { name: label });
const dateOf = (number: number, label: string) => entry(number).getByLabelText(label);
/** The id of the unit; no conversion leads to it. */
const PACKAGE = '4';
const ADD = 'Add a stock entry';

async function add(user: User, number: number, entered?: string): Promise<void> {
  await user.click(button(ADD));
  await focused(() => amount(number));
  if (entered !== undefined) {
    await user.type(amount(number), entered);
  }
}
async function bodyOf(server: FakeServer): Promise<ProductCreateRequest> {
  return await (created(server).at(-1) as Request).clone().json() as ProductCreateRequest;
}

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
    await user.selectOptions(inEntry(2, 'Unit', 'combobox'), 'Kilogram (kg)');
    await user.selectOptions(inEntry(2, 'Location', 'combobox'), 'Pantry');
    await user.type(inEntry(2, 'Note on this stock entry'), 'Open bag');
    await user.click(inEntry(2, 'Already opened', 'checkbox'));
    await pageHas(() => optionsOf('Key').includes('Initial stock') || undefined);
    expect(choice('Key')).toHaveValue('');
    expect(optionsOf('Key')[0]).toBe('The key provided for the initial stock');
    await user.click(button('Save & next'));
    await pageShows('The initial stock of “Barley” has been booked.');
    expect(await bodyOf(server)).toMatchObject({
      initialStock: [{ amount: 500, unit: '1', locationId: 1 }, { amount: 1.5, locationId: 3, opened: true, note: 'Open bag' }],
      initialStockBooking: { type: 'INVENTORY', useDefaults: true },
    });
    expect((await bodyOf(server)).initialStockBooking).not.toHaveProperty('keyId');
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
    await pageHas(() => optionsOf('Key').includes('Initial purchase') || undefined);
    expect(choice('Key')).toHaveValue('');
    expect(optionsOf('Key')).not.toContain('Count correction');
    await user.selectOptions(choice('Key'), 'Initial purchase');
    await user.type(inEntry(1, 'Price of the whole amount (EUR)'), '2.49');
    await user.click(button('Save & next'));
    await pageShows('The initial stock of “Barley” has been booked.');
    expect(await bodyOf(server)).toMatchObject({ initialStock: [{ price: 2.49 }],
      initialStockBooking: { type: 'PURCHASE', keyId: 13 } });
    expect(state.initialBookings).toMatchObject([{ type: 'PURCHASE', key: 'Initial purchase' }]);
  });

  it('W05.4: unit and location follow the product until they are changed', async () => {
    const { user } = await open(booker());
    await add(user, 1);
    expect(inEntry(1, 'Unit', 'combobox')).toHaveDisplayValue('Gram (g)');
    expect(inEntry(1, 'Location', 'combobox')).toHaveDisplayValue('Fridge');
    await user.selectOptions(choice('Default location'), 'Pantry');
    await user.selectOptions(choice('Purchase unit'), 'Kilogram');
    await waitFor(() => expect(inEntry(1, 'Unit', 'combobox')).toHaveDisplayValue('Kilogram (kg)'));
    expect(inEntry(1, 'Location', 'combobox')).toHaveDisplayValue('Pantry');
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Freezer');
    await user.selectOptions(choice('Default location'), 'Fridge');
    expect(inEntry(1, 'Location', 'combobox')).toHaveDisplayValue('Freezer');
  });

  it('W05.4, FM-BK-7: what the server works out is left empty and said; it can be switched off', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '1');
    expect(dateOf(1, 'Due date')).toHaveAccessibleDescription(/worked out from the entries of the product/);
    await user.click(check('Work out empty fields from the product'));
    expect(dateOf(1, 'Due date')).not.toHaveAccessibleDescription(/worked out/);
    await user.click(button('Save & next'));
    await pageShows('The initial stock of “Barley” has been booked.');
    const body = await bodyOf(server);
    expect(body.initialStockBooking).toMatchObject({ useDefaults: false });
    expect(Object.keys(body.initialStock?.[0] ?? {}).sort()).toEqual(['amount', 'locationId', 'unit']);
  });

  it('W05.4, FM-P-4: the entry names the barcode of its package, unless it is of no package', async () => {
    const { user, server, state } = await openWithChocolate(booker());
    await add(user, 1, '2');
    await add(user, 2, '3');
    await user.click(inEntry(2, `Of the package with the barcode ${CHOCOLATE}`, 'checkbox'));
    await user.click(button('Save & next'));
    await pageShows('The initial stock of “Milk chocolate” has been booked.');
    const { initialStock } = await bodyOf(server);
    expect(initialStock?.map(({ barcode }) => barcode)).toEqual([CHOCOLATE, undefined]);
    expect(state.stock.slice(-2).map(({ barcodeId }) => barcodeId !== undefined)).toEqual([true, false]);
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
    await user.selectOptions(inEntry(2, 'Unit', 'combobox'), PACKAGE);
    await user.type(dateOf(1, 'Purchase date'), '2999-12-31');
    await user.click(button('Save & next'));
    await waitFor(() => expect(dateOf(1, 'Purchase date')).toBeInvalid());
    expect(inEntry(2, 'Unit', 'combobox')).toBeValid();
    await user.clear(dateOf(1, 'Purchase date'));
    await replace(user, name(), 'Barley');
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
    await user.click(button('Save & next'));
    await focused(() => confirmation);
    expect(created(server)).toEqual([]);
    await user.click(confirmation);
    await user.click(button('Save & next'));
    await pageShows('The initial stock of “Barley” has been booked.');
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
    await user.click(button('Save & next'));
    await pageShows('The initial stock of “Barley” has been booked.');
    expect((await bodyOf(server)).initialStock?.[0]).not.toHaveProperty('dueDate');
  });

  it('FM-P-6: a location deactivated meanwhile is refused at its field; the list is read again, and the form refuses it itself', async () => {
    const { user, server, state } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '1');
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Pantry');
    const reads = server.requestsTo('GET', LOCATIONS_PATH).length;
    Object.assign(state.locations.locations[2]!, { active: false });
    await user.click(button('Save & next'));
    await waitFor(() => expect(inEntry(1, 'Location', 'combobox')).toBeInvalid());
    await waitFor(() => expect(inEntry(1, 'Location', 'combobox')).toHaveDisplayValue('Pantry (inactive)'));
    expect(server.requestsTo('GET', LOCATIONS_PATH)).toHaveLength(reads + 1);
    await user.click(button('Save & next'));
    await settle();
    expect(created(server)).toHaveLength(1);
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Fridge');
    await user.click(button('Save & next'));
    await pageShows('The initial stock of “Barley” has been booked.');
  });

  it('FM-P-6: a key type without a usable key is refused at the key', async () => {
    const { user } = await open(booker({ arrange: (state) => {
      state.keys.keys.filter(({ id }) => state.initialStockKeys.includes(id)).forEach((key) => Object.assign(key, { active: false }));
    } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '1');
    await pageHas(() => optionsOf('Key').includes('Count correction') || undefined);
    await user.click(button('Save & next'));
    await waitFor(() => expect(choice('Key')).toBeInvalid());
    await focused(() => choice('Key'));
    await user.selectOptions(choice('Key'), 'Count correction');
    await user.click(button('Save & next'));
    await pageShows('The initial stock of “Barley” has been booked.');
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
    await user.click(button('Save & next'));
    await pageShows('The initial stock of “Barley” has been booked.');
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
    await app.user.click(button('Save & next'));
    return app;
  }

  it('W05.5: it was booked with the product: said so, and nothing is sent twice', async () => {
    const { server, state } = await saveBarley({ before: (fake) => losing(fake) });
    await pageShows('The initial stock of “Barley” has been booked.');
    expect(created(server)).toHaveLength(1);
    expect(state.initialBookings).toHaveLength(1);
  });

  it('W05.5, FM-P-6: stock used up, moved or changed before the page looked was booked all the same', async () => {
    await saveBarley({ arrange: (state, server) => losing(server, () =>
      Object.assign(state.stock.at(-1) ?? {}, { amount: 0, locationId: 2, closed: true })) });
    await pageShows('The initial stock of “Barley” has been booked.');
  });

  it('W05.5: a product without any booking certainly has none', async () => {
    await saveBarley({ arrange: (state, server) => losing(server, () => {
      state.stock.splice(0);
      state.initialBookings.splice(0);
    }) });
    await pageShows('“Barley” has been created, but no initial stock was booked with it.');
    expect(plain(document.body.textContent)).not.toContain('has been booked');
  });

  const NOT_KNOWN = 'it is not known whether the initial stock you entered was booked';
  async function nobodyKnows(): Promise<void> {
    await pageShows(NOT_KNOWN);
    expect(plain(document.body.textContent)).not.toContain('has been booked');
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
    await pageShows('The initial stock of “Barley” has been booked.');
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
    await pageShows('The initial stock of “Barley” has been booked.');
  });

  it('W05.5, FM-BK-18: a later booking of the product does not hide the one it began with', async () => {
    await saveBarley({ arrange: (state, server) => losing(server, () => {
      const [first] = state.initialBookings.slice(-1) as [InitialBooking];
      state.initialBookings.push({ ...first, type: 'CONSUME', createdAt: new Date(Date.parse(first.createdAt) + 1000).toISOString() });
    }) });
    await pageShows('The initial stock of “Barley” has been booked.');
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
    await user.selectOptions(inEntry(2, 'Unit', 'combobox'), 'Kilogram (kg)');
    await user.selectOptions(inEntry(2, 'Location', 'combobox'), 'Pantry');
    await user.type(inEntry(2, 'Price of the whole amount (EUR)'), '2.5');
    await user.type(dateOf(2, 'Due date'), '2027-03-01');
    await user.type(dateOf(2, 'Chill from'), '2027-02-01');
    await user.click(inEntry(2, 'Already opened', 'checkbox'));
    await user.type(text('Note'), 'Counted');
    await user.click(button('Save & next'));
  }

  it('W05.5, FM-P-6: the journal shows every entry as it was sent: booked', async () => {
    await saveTwoEntries(() => undefined);
    await pageShows('The initial stock of “Barley” has been booked.');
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
    await user.click(button('Save & next'));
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
    button('Save & next').focus();
    await user.keyboard('{Enter}');
    await pageShows('The initial stock of “Barley” has been booked.');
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
    await user.click(button('Save & next'));
    await waitFor(() => expectBusyWithFocus(button('Save & next')));
    await user.click(button('Remove stock entry 1'));
    await user.click(button(ADD));
    expect(screen.queryByRole('group', { name: 'Stock entry 2' })).toBeNull();
    expect(amount(1)).toHaveValue('1');
    held.open();
    await pageShows('The initial stock of “Barley” has been booked.');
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
    await user.click(button('Save'));
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(router.currentRoute.value.path).toBe('/caller');
    await pageShows('The initial stock of “Barley” has been booked.');
    expect(state.initialBookings).toHaveLength(1);
    expect(revision.value, 'pages that show stock read it again').toBe(before + 1);
    expect(button('New product')).toHaveFocus();
  });

  it('W05.4, W05.5: "Save" opens the product and says there that the stock is booked', async () => {
    const { user, router } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await user.click(button('Save'));
    await routeIs(router, ({ path }) => expect(path).toBe('/products/100'));
    await pageShows('The initial stock of “Barley” has been booked.');
  });
});
