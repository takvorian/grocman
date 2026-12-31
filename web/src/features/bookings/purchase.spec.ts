import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { openBooking, stockChanged } from '@/shared/booking';
import { settle } from '@/test/app';
import { chooseAnother, confirmation, findProduct, openedDialog, renderBooking, renderStockForBooking } from '@/test/booking/bookingPages';
import { bookingsTo, isBooking, loseAnswers, PACK, reversalOf, type BookingState } from '@/test/booking/bookingServer';
import { holdBookings, type HeldRequests } from '@/test/booking/heldBookings';
import { PURCHASES } from '@/test/booking/stockInServer';
import { onPage, pageBecomes, removed } from '@/test/events';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { SCAN_PATH } from '@/test/labels/labelsServer';
import { LOCATIONS_PATH } from '@/test/locations/locationsServer';
import { invalid, problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, plain, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { installFakeCamera } from '@/test/scan/fakeCamera';
import { named } from '@/test/stock/stockPages';
import { GRAM, MILLILITRE, PIECE } from '@/test/stock/stockServer';
import type { UnitRef } from '@/api';

const PAGE = '/bookings/purchase';
const PACKAGE = '4001234567893';
/** What the package waits for: the units an amount of it can be entered in. */
const UNITS_OF_MILK = '/api/v1/products/1/units';
const isOfPackage = ({ url }: Request): boolean => new URL(url).searchParams.get('productBarcodeId') === '11';
const keys = simulateKeys();
const press = (user: User, name: string) => user.click(screen.getByRole('button', { name: named(name) }));
const said = (text: string) => onPage(() => screen.queryByText((_, element) => element !== null
  && element.children.length === 0 && plain(element.textContent).includes(text)));
/** The fields of an entry, from 1. */
const entry = (number: number) => within(screen.getByRole('group', { name: `Entry ${number}` }));
const entries = () => screen.queryAllByRole('group', { name: /^Entry \d$/ });
const amount = (number = 1) => entry(number).getByRole('textbox', { name: 'Amount' });
const unit = (number = 1) => entry(number).getByRole('combobox', { name: 'Unit' });
const price = (number = 1) => entry(number).getByRole('textbox', { name: 'Price of the whole amount (EUR)' });
const location = (number = 1) => entry(number).getByRole('combobox', { name: 'Location' });
const due = (number = 1) => entry(number).getByLabelText('Due date');
const chill = (number = 1) => entry(number).getByLabelText('Chill from');
const freezeAnyway = (number = 1) => entry(number).queryByRole('checkbox', { name: 'Freeze it anyway' });
const book = (user: User) => press(user, 'Book purchase');
const booked = async (server: FakeServer) => (await sent(bookingsTo(server, PURCHASES).at(-1))) as { lines: Record<string, unknown>[] };
const previews = (server: FakeServer) => server.requestsTo('POST', PURCHASES).filter((request) => !isBooking(request));
/** The server has answered to the amount: its price is proposed, so nothing about the entry changes any more. */
const priced = (value: string, number = 1) => pageBecomes(() => expect(price(number)).toHaveValue(value));
/** The proposals of the server are in the fields. */
const proposed = () => pageBecomes(() => expect(location()).not.toHaveValue(''));

async function scan(user: User, code: string): Promise<void> {
  keys.likeScanner();
  await user.keyboard(`${code}{Enter}`);
  keys.likePerson();
}

/** It goes on: Vue takes an event for older than a handler added within the same millisecond. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('one entry (W19.5, FM-BK-7)', () => {
  it('W19.5, W00.2: everything but the amount is proposed by the server; what the form shows is booked', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    expect(screen.getByRole('heading', { level: 1, name: 'Book purchase' })).toBeInTheDocument();
    await findProduct(user, 'Milk');
    await pageBecomes(() => expect(amount()).toHaveFocus());
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Fridge'));
    expect(unit()).toHaveDisplayValue('Package (pack)');
    expect(due()).toHaveValue('2027-01-02');
    expect(chill()).toHaveValue('2026-12-31');
    expect(location()).toHaveAccessibleDescription('Proposed');
    expect(screen.getByLabelText('Purchase date')).toHaveValue('2026-12-26');
    await user.type(amount(), '2');
    await said('Goes into the stock as 2,000 ml');
    await pageBecomes(() => expect(price()).toHaveValue('2.38'));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Store' }), 'ALDI');
    await pageBecomes(() => expect(price()).toHaveAccessibleDescription('Proposed from the price of 12/14/2026 at ALDI'));
    await book(user);
    await confirmation('Purchased: 2 pack Milk');
    expect(await booked(server)).toEqual({ keyId: 98, lines: [{ productId: 1, amount: 2, unit: '4', locationId: 1, storeId: 1,
      purchasedOn: '2026-12-26', dueDate: '2027-01-02', chillFrom: '2026-12-31', price: 2.38, leaveEmpty: ['CONTAINER_TYPE', 'TARE_WEIGHT'] }] });
    expect(state.stock.products[0]?.entries).toHaveLength(3);
    expect(screen.getByRole('searchbox')).toHaveFocus(); // ready for the next one
  });

  it('FM-BK-7: every field of an entry is sent as entered', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Flour');
    await proposed();
    await user.type(amount(), '500');
    await user.type(price(), '1.5');
    await said('Goes into the stock as 500 g, €0.003 per g');
    await user.selectOptions(location(), 'Fridge');
    await user.click(entry(1).getByRole('checkbox', { name: 'Already opened' }));
    await user.selectOptions(entry(1).getByRole('combobox', { name: 'Container type' }), 'Clip jar 1 l');
    await pageBecomes(() => expect(entry(1).getByRole('textbox', { name: 'Tare (g)' })).toHaveValue('345'));
    await user.type(entry(1).getByRole('textbox', { name: 'Note on this stock entry' }), ' open bag ');
    await user.type(chill(), '2027-01-01');
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'market');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Key' }), 'Gift');
    await user.clear(screen.getByLabelText('Purchase date'));
    await user.type(screen.getByLabelText('Purchase date'), '2026-12-20');
    await pageBecomes(() => expect(due()).toHaveValue('2027-06-18')); // follows the purchase date
    await book(user);
    await confirmation('Purchased: 500 g Flour');
    expect(await booked(server)).toEqual({ keyId: 99, note: 'market', lines: [{ productId: 2, amount: 500, unit: '1', locationId: 1,
      purchasedOn: '2026-12-20', dueDate: '2027-06-18', chillFrom: '2027-01-01', opened: true, containerTypeId: 1, tareWeight: 345, price: 1.5, note: 'open bag' }] });
  });

  it('W19.5: without an amount nothing is sent; the amount says why and has the focus', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await book(user);
    expect(amount()).toBeInvalid();
    expect(amount()).toHaveFocus();
    expect(bookingsTo(server, PURCHASES)).toHaveLength(0);
  });

  it('D62, FM-BK-6: booked right after the last key: nothing the user has not seen is booked, the form shows and names it; the next press books', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      state.details[2] = { ...state.details[2], dueDaysAfterFreezing: 90 };
    } });
    await findProduct(user, 'Flour');
    await proposed();
    await user.type(amount(), '500');
    await user.selectOptions(location(), 'Freezer');
    await book(user);
    await said('the proposals have been adapted to your input. Please check them and book again. Changed: Due date, Price.');
    expect(bookingsTo(server, PURCHASES)).toHaveLength(0);
    await priced('0.5');
    expect(due()).toHaveValue('2027-03-26');
    expect(screen.getByRole('button', { name: 'Book purchase' })).toHaveFocus();
    await book(user);
    await confirmation('Purchased: 500 g Flour');
    expect((await booked(server)).lines).toEqual([expect.objectContaining({ locationId: 2, unit: '1', dueDate: '2027-03-26', price: 0.5 })]);
  });

  it('W19.5, Q-I18N: a location the product lacks must be chosen; the server names a date in the future at the shared field, once', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      state.lacking = { 2: ['defaultLocation'] };
    } });
    await findProduct(user, 'Flour');
    await pageBecomes(() => expect(unit()).toHaveValue('1'));
    await user.type(amount(), '5');
    await said('Goes into the stock as 5 g');
    await book(user);
    expect(location()).toBeInvalid();
    expect(location()).toHaveFocus();
    await user.selectOptions(location(), 'Pantry');
    await press(user, 'Another entry');
    await user.type(amount(2), '6');
    await user.selectOptions(location(2), 'Fridge');
    const day = screen.getByLabelText('Purchase date');
    await user.clear(day);
    await user.type(day, '2027-12-24');
    await said('The date must not be in the future.');
    await book(user);
    await pageBecomes(() => expect(day).toBeInvalid());
    await pageBecomes(() => expect(day).toHaveFocus());
    expect(day).toHaveAccessibleDescription('The date must not be in the future.');
    expect(bookingsTo(server, PURCHASES)).toHaveLength(0);
  });
});

describe('proposals (W19.5, FM-BK-12, D57)', () => {
  it('FM-BK-12: the due date follows the location until the user enters one, which no proposal replaces', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      state.details[2] = { ...state.details[2], dueDaysAfterFreezing: 90 };
    } });
    await findProduct(user, 'Flour');
    await pageBecomes(() => expect(due()).toHaveValue('2027-06-24'));
    await user.selectOptions(location(), 'Freezer');
    await pageBecomes(() => expect(due()).toHaveValue('2027-03-26'));
    await user.clear(due());
    await user.type(due(), '2027-02-02');
    await user.selectOptions(location(), 'Pantry');
    await user.type(amount(), '5');
    await said('Goes into the stock as 5 g');
    expect(due()).toHaveValue('2027-02-02');
    await book(user);
    await confirmation('Purchased: 5 g Flour');
    expect((await booked(server)).lines[0]).toMatchObject({ dueDate: '2027-02-02', locationId: 3 });
  });

  it('W19.5: an emptied field stays empty, also when its proposal changes, and is booked empty', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await pageBecomes(() => expect(due()).toHaveValue('2027-01-02'));
    await user.clear(due());
    await user.type(amount(), '1');
    await user.selectOptions(location(), 'Pantry');
    await said('Goes into the stock as 1,000 ml');
    expect(due()).toHaveValue('');
    expect(due()).toHaveAccessibleDescription('Empty: never expires');
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    expect(await booked(server)).not.toHaveProperty('useDefaults');
    expect((await booked(server)).lines[0]).toMatchObject({ leaveEmpty: ['DUE_DATE', 'CHILL_FROM', 'CONTAINER_TYPE', 'TARE_WEIGHT'] });
    expect((await booked(server)).lines[0]).not.toHaveProperty('dueDate');
    expect(state.stock.products[0]?.entries.at(-1)?.entry).not.toHaveProperty('dueDate');
    expect(await sent(previews(server).at(-1))).toMatchObject({ lines: [{ leaveEmpty: ['DUE_DATE'] }] }); // the user has emptied only this
  });

  it('D62, FM-BK-10: without a purchase date nothing counts from the purchase; what is bought opened still has the days after opening', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await pageBecomes(() => expect(due()).toHaveValue('2027-01-02'));
    await user.clear(screen.getByLabelText('Purchase date'));
    await pageBecomes(() => expect(due()).toHaveValue(''));
    expect(chill()).toHaveValue('');
    expect(screen.getByLabelText('Purchase date')).toHaveValue('');
    await user.click(entry(1).getByRole('checkbox', { name: 'Already opened' }));
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    await user.type(amount(), '1');
    await priced('1.19');
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    expect((await booked(server)).lines[0]).toMatchObject({ dueDate: '2026-12-29', leaveEmpty: ['PURCHASED_ON', 'CONTAINER_TYPE', 'TARE_WEIGHT'] });
    const [bought] = state.stock.products[0]?.entries.slice(-1) ?? [];
    expect(bought?.entry).toMatchObject({ dueDate: '2026-12-29', openedOn: '2026-12-26' });
    expect(bought?.entry).not.toHaveProperty('purchasedOn');
  });

  it('D62, FM-CT-2: without the container that is proposed no tare is proposed either; both are booked empty', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      state.details[2] = { ...state.details[2], defaultContainerType: { id: 1, name: 'Clip jar 1 l' } };
    } });
    await findProduct(user, 'Flour');
    const container = () => entry(1).getByRole('combobox', { name: 'Container type' });
    const tare = () => entry(1).getByRole('textbox', { name: 'Tare (g)' });
    await pageBecomes(() => expect(tare()).toHaveValue('345'));
    await user.selectOptions(container(), '');
    await pageBecomes(() => expect(tare()).toHaveValue(''));
    await user.type(amount(), '5');
    await priced('0.005');
    expect(container()).toHaveValue('');
    await book(user);
    await confirmation('Purchased: 5 g Flour');
    expect((await booked(server)).lines[0]).toMatchObject({ leaveEmpty: ['CHILL_FROM', 'CONTAINER_TYPE', 'TARE_WEIGHT'] });
  });

  it('FM-CH-1: "chill from" goes with a due date the user empties and comes back with one; what the user enters there stays', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await pageBecomes(() => expect(chill()).toHaveValue('2026-12-31'));
    await user.clear(due());
    await pageBecomes(() => expect(chill()).toHaveValue(''));
    await user.type(amount(), '1');
    await priced('1.19');
    expect(chill()).toHaveValue('');
    await user.type(due(), '2027-01-02');
    await pageBecomes(() => expect(chill()).toHaveValue('2026-12-31'));
    await user.clear(due());
    await pageBecomes(() => expect(chill()).toHaveValue(''));
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    expect((await booked(server)).lines[0]).not.toHaveProperty('chillFrom');
    await findProduct(user, 'Milk');
    await pageBecomes(() => expect(due()).toHaveValue('2027-01-02'));
    await user.type(amount(), '1');
    await user.clear(due());
    await pageBecomes(() => expect(chill()).toHaveValue(''));
    await user.type(chill(), '2027-01-03');
    await priced('1.19');
    await book(user);
    await pageBecomes(() => expect(bookingsTo(server, PURCHASES)).toHaveLength(2));
    expect((await booked(server)).lines[0]).toMatchObject({ chillFrom: '2027-01-03' });
  });

  it('W19.5: what is entered is what the server is asked with: "already opened" and the time; the due date follows', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await pageBecomes(() => expect(due()).toHaveValue('2027-01-02'));
    expect(unit()).toHaveAccessibleDescription('Proposed');
    await user.click(entry(1).getByRole('checkbox', { name: 'Already opened' }));
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    await user.type(screen.getByLabelText('Time'), '2026-12-25T18:30');
    await pageBecomes(() => expect(screen.getByLabelText('Purchase date')).toHaveValue('2026-12-25'));
    expect(await sent(previews(server).at(-1))).toMatchObject({ occurredAt: '2026-12-25T17:30:00.000Z', lines: [{ opened: true }] });
  });

  it('D35: a product that never expires has no due date', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      state.details[2] = { ...state.details[2], neverExpires: true };
    } });
    await findProduct(user, 'Flour');
    await said('This product never expires and has no due date.');
    await proposed();
    expect(entry(1).queryByLabelText('Due date')).toBeNull();
    await user.type(amount(), '5');
    await priced('0.005');
    await book(user);
    await confirmation('Purchased: 5 g Flour');
    expect((await booked(server)).lines[0]).not.toHaveProperty('dueDate');
  });

  it('W00.7: proposals are no input: leaving asks nothing, also after an entry was added and removed', async () => {
    const { user, router } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await press(user, 'Another entry');
    await pageBecomes(() => expect(location(2)).toHaveDisplayValue('Fridge'));
    await pageBecomes(() => expect(amount(2)).toHaveFocus());
    await press(user, 'Remove entry 2');
    await pageBecomes(() => expect(entries()).toHaveLength(1));
    await pageBecomes(() => expect(amount()).toHaveFocus());
    await router.push('/stock');
    expect(router.currentRoute.value.path).toBe('/stock');
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('FM-K-4, W19.5: what the server refuses is said before booking', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (_state, server) => {
      // the conversion was deleted after its unit was offered
      server.on('GET', '/api/v1/products/2/units', () => jsonResponse([GRAM, PIECE]));
    } });
    await findProduct(user, 'Flour');
    await proposed();
    await user.type(amount(), '5');
    await pageBecomes(() => expect(unit()).toHaveTextContent('pcs'));
    await user.selectOptions(unit(), 'pcs');
    await said('There is no conversion from pcs to g (product: Flour).');
    await book(user);
    await pageBecomes(() => expect(unit()).toBeInvalid());
  });
});

describe('the price (FM-PR-5, D62)', () => {
  it('D62: a changed price is booked instead of the proposal, and stays when the amount changes', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '1');
    await pageBecomes(() => expect(price()).toHaveValue('1.19'));
    await user.clear(price());
    await user.type(price(), '0.99');
    await said('€0.001 per ml');
    await user.type(amount(), '0');
    await said('Goes into the stock as 10,000 ml');
    expect(price()).toHaveValue('0.99');
    await book(user);
    await confirmation('Purchased: 10 pack Milk');
    expect((await booked(server)).lines[0]).toMatchObject({ amount: 10, price: 0.99 });
  });

  it('D62: an emptied price stays empty and is not booked', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '1');
    await pageBecomes(() => expect(price()).toHaveValue('1.19'));
    await user.clear(price());
    await user.type(amount(), '2');
    await said('Goes into the stock as 12,000 ml');
    expect(price()).toHaveValue('');
    await book(user);
    await confirmation('Purchased: 12 pack Milk');
    expect((await booked(server)).lines[0]).not.toHaveProperty('price');
  });

  it('D62: a proposal is taken back as soon as the amount it was made for changes', async () => {
    const { user } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '1');
    await pageBecomes(() => expect(price()).toHaveValue('1.19'));
    await user.type(amount(), '0');
    expect(price()).toHaveValue('');
    await pageBecomes(() => expect(price()).toHaveValue('11.9'));
    await said('Goes into the stock as 10,000 ml, €0.0012 per ml'); // that of the proposal, as the server says it
    await user.clear(price());
    await pageBecomes(() => expect(entry(1).getByText(/Goes into the stock as/)).not.toHaveTextContent('per ml'));
  });

  it('D62: a proposal is taken back as soon as the store it was made for changes', async () => {
    const { user } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '1');
    await priced('1.19');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Store' }), 'ALDI');
    expect(price()).toHaveValue('');
    await priced('1.19');
  });

  it.each([
    ['of a day at an unknown store', 'Flour', '500', '0.5', 'Proposed from the price of 12/01/2026'],
    ['of the package, without a day', PACKAGE, undefined, '1.19', 'Proposed from the last price of this package'],
  ])('D62: says where the price comes from: %s', async (_name, product, typed, expected, origin) => {
    const { user } = await renderBooking(PAGE);
    await user.type(screen.getByRole('searchbox'), `${product}{Enter}`);
    await onPage(() => screen.queryByText(typed === undefined ? 'Milk' : product, { selector: 'strong' }));
    await proposed();
    if (typed !== undefined) {
      await user.type(amount(), typed);
    }
    await pageBecomes(() => expect(price()).toHaveValue(expected));
    expect(price()).toHaveAccessibleDescription(origin);
  });

  it('FM-CK-9, D62: a dish has no price proposal; a price given is booked', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Stew');
    await pageBecomes(() => expect(entry(1).getByRole('combobox', { name: 'Container type' })).toHaveDisplayValue('Screw jar'));
    expect(entry(1).getByRole('textbox', { name: 'Tare (g)' })).toHaveValue('240.5');
    await user.type(amount(), '3');
    await said('Goes into the stock as 3 pcs');
    expect(price()).toHaveValue('');
    await user.type(price(), '4.5');
    await said('€1.50 per pcs');
    await book(user);
    await confirmation('Purchased: 3 pcs Stew');
    expect((await booked(server)).lines[0]).toMatchObject({ productId: 7, price: 4.5, containerTypeId: 2, tareWeight: 240.5 });
  });
});

describe('from the press to the answer (FM-BK-6, D62)', () => {
  async function held(kind: 'booking' | 'preview', arrange: (state: BookingState, server: FakeServer) => void = () => undefined) {
    let requests: HeldRequests | undefined;
    const page = await renderBooking(PAGE, { arrange: (state, server) => {
      arrange(state, server);
      requests = holdBookings(server, PURCHASES, kind);
    } });
    await findProduct(page.user, 'Milk');
    await proposed();
    return { ...page, held: requests as HeldRequests, arrived: (count: number) => pageBecomes(() => expect(requests?.waiting).toHaveLength(count)) };
  }

  it('D62: a price nobody has seen is not booked: pressed while the server is asked, it is shown and named first', async () => {
    const { user, server, held: { arm, waiting }, arrived } = await held('preview');
    arm();
    await user.type(amount(), '2');
    await arrived(1);
    await book(user);
    expect(price()).toHaveValue('');
    waiting[0]?.();
    await said('This time nothing was booked: the proposals have been adapted to your input. Please check them and book again. Changed: Price.');
    expect(screen.queryByText(/earlier booking/)).toBeNull();
    await priced('2.38');
    expect(bookingsTo(server, PURCHASES)).toHaveLength(0);
    await book(user);
    await confirmation('Purchased: 2 pack Milk');
    expect((await booked(server)).lines[0]).toMatchObject({ price: 2.38 });
  });

  it('D62: what was said about a press goes as soon as something is entered, chosen or added', async () => {
    const { user } = await held('booking');
    const gone = () => pageBecomes(() => expect(screen.queryByText(/This time nothing was booked/)).toBeNull());
    await user.type(amount(), '2');
    await book(user);
    await said('Changed: Price.');
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'x');
    await gone();
    await user.type(amount(), '0');
    await book(user);
    await said('Changed: Price.');
    await press(user, 'Another entry');
    await gone();
    await user.type(amount(2), '3');
    await book(user);
    await said('Changed: entry 2: Unit, entry 2: Location');
  });

  it('FM-BK-6: a proposal that changes between the press and the lost answer changes nothing: bought once, with the same key and body', async () => {
    const { user, server, state, held: { arm, waiting }, arrived } = await held('booking', (_state, fake) => loseAnswers(fake, PURCHASES));
    await user.type(amount(), '1');
    await priced('1.19');
    arm();
    await book(user);
    await arrived(1);
    const asked = previews(server).length;
    state.details[1] = { ...state.details[1], defaultLocation: { id: 3, name: 'Pantry' } };
    state.prices.unshift({ productId: 1, date: '2026-12-26', perUnit: 0.002 });
    stockChanged();
    await pageBecomes(() => expect(previews(server).length).toBeGreaterThan(asked));
    waiting[0]?.();
    await said('Nobody knows whether this was booked.');
    expect([price(), location()].map((field) => (field as HTMLInputElement).value)).toEqual(['1.19', '1']);
    await book(user);
    await arrived(2);
    waiting[1]?.();
    await confirmation('Purchased: 1 pack Milk');
    const [first, second] = bookingsTo(server, PURCHASES);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-6: from the press on neither mouse nor keys nor a scan change the form', async () => {
    const { user, server, state, held: { arm, waiting }, arrived } = await held('booking', (_state, fake) => loseAnswers(fake, PURCHASES));
    await user.type(amount(), '1');
    await priced('1.19');
    arm();
    await book(user);
    await arrived(1);
    const store = screen.getByRole('combobox', { name: 'Store' });
    await user.selectOptions(store, 'ALDI');
    await user.click(entry(1).getByRole('checkbox', { name: 'Already opened' }));
    await press(user, 'Another entry');
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'late');
    await scan(user, PACKAGE);
    waiting[0]?.();
    await said('Nobody knows whether this was booked.');
    expect(store).toHaveValue('');
    expect(entry(1).getByRole('checkbox', { name: 'Already opened' })).not.toBeChecked();
    expect(screen.getByRole('textbox', { name: 'Note' })).toHaveValue('');
    expect(entries()).toHaveLength(1);
    await book(user);
    await arrived(2);
    waiting[1]?.();
    await confirmation('Purchased: 1 pack Milk');
    const [first, second] = bookingsTo(server, PURCHASES);
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });

  /** Two packages are booked, but the answer is lost; then the amount becomes 3 and the button is pressed at once. */
  async function anotherAfterLost(isDown: () => boolean) {
    const page = await renderBooking(PAGE, { arrange: (_state, fake) => {
      loseAnswers(fake, PURCHASES);
      const answer = fake.handlerFor('POST', PURCHASES);
      fake.on('POST', PURCHASES, (request) => (isDown() ? Promise.reject(new TypeError('no connection')) : answer(request)));
    } });
    await findProduct(page.user, 'Milk');
    await proposed();
    await page.user.type(amount(), '2');
    await priced('2.38');
    await book(page.user);
    await said('Nobody knows whether this was booked.');
    expect(page.state.transactions).toHaveLength(1);
    return page;
  }

  it('FM-BK-6, D54, D62: after a lost answer a press that stops speaks of itself only; the warning about the earlier booking stays', async () => {
    const { user, state } = await anotherAfterLost(() => false);
    await user.clear(amount());
    await user.type(amount(), '3');
    await book(user);
    await said('The server did not answer to an earlier booking of this form: nobody knows whether it was booked.');
    await said('This time nothing was booked: the proposals have been adapted');
    await said('What you have entered now would be booked in addition. Please look in the stock first.');
    await priced('3.57');
    await book(user);
    await confirmation('Purchased: 3 pack Milk');
    expect(state.transactions).toHaveLength(2);
    await pageBecomes(() => expect(screen.queryByText(/earlier booking/)).toBeNull());
  });

  it('FM-BK-6, D54: the same while the server stays away; what was entered at first is still a repetition', async () => {
    let isDown = false;
    const { user, state } = await anotherAfterLost(() => isDown);
    isDown = true;
    await user.clear(amount());
    await user.type(amount(), '3');
    await book(user);
    await said('This time nothing was booked: whether the proposals fit your input could not be checked.');
    await said('nobody knows whether it was booked. What you have entered now would be booked in addition.');
    isDown = false;
    await user.clear(amount());
    await user.type(amount(), '2');
    await priced('2.38');
    await said('it is not booked twice');
    expect(screen.queryByText(/earlier booking/)).toBeNull();
    await book(user);
    await confirmation('Purchased: 2 pack Milk');
    expect(state.transactions).toHaveLength(1);
  });

  it('W19.5: when the proposals cannot be checked that is said; the next press books what is shown', async () => {
    let isDown = false;
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      const answer = fake.handlerFor('POST', PURCHASES);
      fake.on('POST', PURCHASES, (request) => (isDown && !isBooking(request) ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await findProduct(user, 'Milk');
    await proposed();
    isDown = true;
    await user.type(amount(), '1');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    expect(bookingsTo(server, PURCHASES)).toHaveLength(0);
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    expect((await booked(server)).lines[0]).toMatchObject({ unit: '4', locationId: 1, dueDate: '2027-01-02' });
    expect((await booked(server)).lines[0]).not.toHaveProperty('price');
  });
});

describe('several entries (W19.5)', () => {
  it('D62: what nobody knows, for no preview has answered, is not booked as empty: the booking sets it, and the fields say so', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      const answer = fake.handlerFor('POST', PURCHASES);
      fake.on('POST', PURCHASES, (request) => (isBooking(request) ? answer(request) : Promise.reject(new TypeError('no connection'))));
    } });
    await findProduct(user, 'Milk');
    await said('What would be booked could not be determined.');
    const day = () => screen.getByLabelText('Purchase date');
    [due(), chill(), day()].forEach((field) => expect(field).toHaveAccessibleDescription('Empty: the booking sets the day'));
    [entry(1).getByRole('combobox', { name: 'Container type' }), entry(1).getByRole('textbox', { name: 'Tare (g)' })]
      .forEach((field) => expect(field).toHaveAccessibleDescription('Empty: the booking sets it'));
    await user.type(amount(), '2');
    await user.selectOptions(unit(), 'Package (pack)');
    await user.selectOptions(location(), 'Fridge');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation('Purchased: 2 pack Milk');
    expect((await booked(server)).lines).toEqual([{ productId: 1, amount: 2, unit: '4', locationId: 1 }]);
    expect(state.stock.products[0]?.entries.at(-1)?.entry).toMatchObject({ dueDate: '2027-01-02', chillFrom: '2026-12-31', purchasedOn: '2026-12-26' });
  });

  it('D62, FM-CT-2: an answer about no container says nothing about the tare of one chosen since: it is not booked as none, and the field says so', async () => {
    let isDown = false;
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      const answer = fake.handlerFor('POST', PURCHASES);
      fake.on('POST', PURCHASES, (request) => (isDown && !isBooking(request) ? problem(503, 'UNAVAILABLE') : answer(request)));
    } });
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '3');
    await priced('3.57');
    const tare = () => entry(1).getByRole('textbox', { name: 'Tare (g)' });
    expect(tare()).not.toHaveAccessibleDescription();
    isDown = true;
    await user.selectOptions(entry(1).getByRole('combobox', { name: 'Container type' }), 'Clip jar 1 l');
    await pageBecomes(() => expect(tare()).toHaveAccessibleDescription('Empty: the booking sets it'));
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation('Purchased: 3 pack Milk');
    const [line] = (await booked(server)).lines;
    expect(line).toMatchObject({ containerTypeId: 1 });
    expect(line).not.toHaveProperty('leaveEmpty');
  });

  it('D62: a unit proposed anew beside an amount stops one press, but not for an amount entered beside it', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '3');
    await priced('3.57');
    state.details[1] = { ...state.details[1], purchaseUnit: MILLILITRE };
    stockChanged();
    await pageBecomes(() => expect(unit()).toHaveDisplayValue('ml'));
    await user.clear(amount());
    await user.type(amount(), '400'); // beside the unit that is there now
    await said('Goes into the stock as 400 ml');
    await book(user);
    await confirmation('Purchased: 400 ml Milk');
    expect(bookingsTo(server, PURCHASES)).toHaveLength(1);
    expect(screen.queryByText(/This time nothing was booked/)).toBeNull();
  });

  it('D62: a unit named at a press is not named again at the next one', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '3');
    await priced('3.57');
    state.details[1] = { ...state.details[1], purchaseUnit: MILLILITRE };
    await user.type(amount(), '0');
    await book(user);
    await said('Changed: Unit');
    await pageBecomes(() => expect(unit()).toHaveDisplayValue('ml'));
    await book(user);
    await confirmation('Purchased: 30 ml Milk');
    expect(bookingsTo(server, PURCHASES)).toHaveLength(1);
  });

  it('W19.5: another entry for another location; store and day are sent with each', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.selectOptions(screen.getByRole('combobox', { name: 'Store' }), 'ALDI');
    await user.type(amount(), '2');
    await press(user, 'Another entry');
    await pageBecomes(() => expect(amount(2)).toHaveFocus());
    await user.type(amount(2), '4');
    await user.selectOptions(location(2), 'Freezer');
    await pageBecomes(() => expect(price(2)).toHaveValue('4.76'));
    await book(user);
    await confirmation('Purchased: 2 pack Milk, 4 pack Milk');
    expect((await booked(server)).lines).toMatchObject([
      { amount: 2, locationId: 1, storeId: 1, purchasedOn: '2026-12-26', price: 2.38 }, { amount: 4, locationId: 2, storeId: 1, purchasedOn: '2026-12-26', price: 4.76 }]);
    expect(state.stock.products[0]?.entries.slice(-2).map(({ entry: made }) => [made.location.name, made.frozenOn])).toEqual([['Fridge', undefined], ['Freezer', '2026-12-26']]);
  });

  it('W19.5: an entry removed while the server is asked leaves the others what they are', async () => {
    let previewsHeld: HeldRequests | undefined;
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      previewsHeld = holdBookings(fake, PURCHASES, 'preview');
    } });
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '2');
    await press(user, 'Another entry');
    await user.selectOptions(location(2), 'Pantry');
    await pageBecomes(() => expect(due(2)).toHaveValue('2027-01-02'));
    previewsHeld?.arm();
    await user.type(amount(2), '4');
    await pageBecomes(() => expect(previewsHeld?.waiting).toHaveLength(1));
    await press(user, 'Remove entry 1');
    previewsHeld?.waiting[0]?.(); // it speaks of two entries
    await pageBecomes(() => expect(entries()).toHaveLength(1));
    expect(amount()).toHaveValue('4');
    expect(amount()).toHaveFocus();
    await pageBecomes(() => expect(previewsHeld?.waiting).toHaveLength(2));
    previewsHeld?.waiting[1]?.();
    await priced('4.76');
    await book(user);
    await confirmation('Purchased: 4 pack Milk');
    expect((await booked(server)).lines).toMatchObject([{ amount: 4, locationId: 3 }]);
  });

  it('W19.5: the answer about an entry that was removed is not that of an equal one added since', async () => {
    let previewsHeld: HeldRequests | undefined;
    const { user } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      previewsHeld = holdBookings(fake, PURCHASES, 'preview');
    } });
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '2');
    await press(user, 'Another entry');
    await user.type(amount(2), '4');
    await pageBecomes(() => expect(entry(2).getByText(/Goes into the stock as/)).toHaveTextContent(/4,000\sml/));
    previewsHeld?.arm();
    await press(user, 'Remove entry 2');
    await press(user, 'Another entry');
    await user.type(amount(2), '4');
    expect(entry(2).queryByText(/Goes into the stock as/)).toBeNull(); // the server has not said anything about the new one
    expect(location(2)).toHaveValue('');
    await pageBecomes(() => expect(previewsHeld?.waiting.length).toBeGreaterThan(0));
    await settle();
    previewsHeld?.waiting.forEach((answer) => answer());
    await pageBecomes(() => expect(entry(2).getByText(/Goes into the stock as/)).toHaveTextContent(/4,000\sml/));
    expect(location(2)).toHaveDisplayValue('Fridge');
  });
});

describe('the freezer (FM-BK-12, D57)', () => {
  const notForFreezing = (state: BookingState): void => {
    state.details[2] = { ...state.details[2], freezable: false };
  };

  it('FM-BK-12: what is not freezable needs the confirmation of its entry before it is booked', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: notForFreezing });
    await findProduct(user, 'Flour');
    await proposed();
    await user.type(amount(), '5');
    await press(user, 'Another entry');
    await user.type(amount(2), '6');
    await user.selectOptions(location(2), 'Freezer');
    await pageBecomes(() => expect(freezeAnyway(2)).toBeInTheDocument());
    await said('Flour is not meant for freezing, but this location is a freezer.');
    expect(freezeAnyway(1)).toBeNull();
    await book(user);
    expect(freezeAnyway(2)).toBeInvalid();
    expect(freezeAnyway(2)).toHaveFocus();
    expect(bookingsTo(server, PURCHASES)).toHaveLength(0);
    await user.click(freezeAnyway(2) as HTMLElement);
    await book(user);
    await confirmation('Purchased: 5 g Flour, 6 g Flour');
    const { lines } = await booked(server);
    expect(lines[0]).not.toHaveProperty('confirmNotFreezable');
    expect(lines[1]).toMatchObject({ locationId: 2, confirmNotFreezable: true });
  });

  it('FM-BK-12, D62: a confirmation nobody has been asked for yet stops the press and is named; that goes at the next press', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: notForFreezing });
    await findProduct(user, 'Flour');
    await proposed();
    await user.type(amount(), '500');
    await priced('0.5');
    await user.selectOptions(location(), 'Freezer');
    await book(user);
    await said('Changed: Freeze it anyway.');
    expect(freezeAnyway()).toBeInTheDocument();
    await book(user);
    await said('Please correct the marked fields');
    expect(screen.queryByText(/This time nothing was booked/)).toBeNull();
    expect(bookingsTo(server, PURCHASES)).toHaveLength(0);
  });

  it('FM-BK-12: another location takes the confirmation back', async () => {
    const { user } = await renderBooking(PAGE, { arrange: notForFreezing });
    await findProduct(user, 'Flour');
    await proposed();
    await user.selectOptions(location(), 'Freezer');
    await pageBecomes(() => expect(freezeAnyway()).toBeInTheDocument());
    await user.click(freezeAnyway() as HTMLElement);
    expect(freezeAnyway()).toBeChecked();
    await user.selectOptions(location(), 'Pantry');
    expect(freezeAnyway()).toBeNull();
    await user.selectOptions(location(), 'Freezer');
    await pageBecomes(() => expect(freezeAnyway()).toBeInTheDocument());
    expect(freezeAnyway()).not.toBeChecked();
  });

  it('D57: removing an entry leaves the confirmation of the one after it', async () => {
    const { user } = await renderBooking(PAGE, { arrange: notForFreezing });
    await findProduct(user, 'Flour');
    await proposed();
    await press(user, 'Another entry');
    await user.selectOptions(location(2), 'Freezer');
    await pageBecomes(() => expect(freezeAnyway(2)).toBeInTheDocument());
    await user.click(freezeAnyway(2) as HTMLElement);
    await press(user, 'Remove entry 1');
    await pageBecomes(() => expect(entries()).toHaveLength(1));
    expect(freezeAnyway()).toBeChecked();
  });

  it('D57: refused although the preview had not asked: the question appears, stays until it is answered, and is booked', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    await findProduct(user, 'Flour');
    await proposed();
    await user.type(amount(), '5');
    await user.selectOptions(location(), 'Freezer');
    await said('Goes into the stock as 5 g');
    notForFreezing(state); // somebody changed the product meanwhile
    await book(user);
    await pageBecomes(() => expect(freezeAnyway()).toBeInTheDocument());
    expect(freezeAnyway()).toHaveAccessibleDescription(/is not meant for freezing. Please confirm/);
    await user.click(freezeAnyway() as HTMLElement);
    await user.click(freezeAnyway() as HTMLElement);
    expect(freezeAnyway()).toHaveFocus();
    await user.click(freezeAnyway() as HTMLElement);
    await book(user);
    await confirmation('Purchased: 5 g Flour');
    expect((await booked(server)).lines[0]).toMatchObject({ confirmNotFreezable: true });
  });
});

describe('scans (W19.5, W00.4, FM-P-4, FM-QR-2)', () => {
  /** The page with Milk, whose package was scanned. */
  async function scanned(arrange?: (state: BookingState, server: FakeServer) => void) {
    const page = await renderBooking(PAGE, arrange === undefined ? {} : { arrange });
    await scan(page.user, PACKAGE);
    await onPage(() => screen.queryByText('Milk', { selector: 'strong' }));
    await pageBecomes(() => expect(amount()).toHaveValue('1'));
    return page;
  }

  it('FM-P-4: a package brings its barcode and its unit; the server converts with the barcode', async () => {
    const { user, server } = await scanned();
    expect(unit()).toHaveDisplayValue('Package (pack)');
    await said('Goes into the stock as 1,000 ml');
    await pageBecomes(() => expect(price()).toHaveValue('1.19'));
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    expect((await booked(server)).lines).toMatchObject([{ productBarcodeId: 11, amount: 1, unit: '4', price: 1.19 }]);
  });

  it('W19.5: the same package again raises the amount scans have made; one the user entered gets another entry', async () => {
    const { user } = await scanned();
    await scan(user, PACKAGE);
    await said('The scanned code 4001234567893 is one more package in entry 1.');
    expect(amount()).toHaveValue('2');
    await user.type(amount(), '0');
    await scan(user, PACKAGE);
    await said('The scanned code 4001234567893 was added as entry 2.');
    expect(amount()).toHaveValue('20');
    expect(amount(2)).toHaveValue('1');
    await scan(user, PACKAGE);
    await pageBecomes(() => expect(amount(2)).toHaveValue('2'));
    await priced('23.8');
    await priced('2.38', 2);
    await book(user);
    await confirmation('Purchased: 20 pack Milk, 2 pack Milk');
    expect(screen.queryByText(/The scanned code/)).toBeNull(); // it was about that booking
  });

  it('W19.5: a price the user entered is that of its amount: a further package is another entry', async () => {
    const { user } = await scanned();
    await pageBecomes(() => expect(price()).toHaveValue('1.19'));
    await user.clear(price());
    await user.type(price(), '0.89');
    await scan(user, PACKAGE);
    await said('was added as entry 2');
    expect([amount(), price()].map((field) => (field as HTMLInputElement).value)).toEqual(['1', '0.89']);
  });

  it('W19.5: into an entry without an amount; the field it was typed into keeps what it had', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    const note = screen.getByRole('textbox', { name: 'Note' });
    await user.type(note, 'x');
    await scan(user, PACKAGE);
    await said('The scanned code 4001234567893 was taken into entry 1.');
    expect(note).toHaveValue('x');
    expect(note).toHaveFocus();
    expect(amount()).toHaveValue('1');
    expect(bookingsTo(server, PURCHASES)).toHaveLength(0);
  });

  it('W19.5: "another entry" is of the same package', async () => {
    const { user, server } = await scanned();
    await user.selectOptions(unit(), 'ml');
    await press(user, 'Another entry');
    await pageBecomes(() => expect(amount(2)).toHaveFocus());
    expect(unit(2)).toHaveDisplayValue('ml');
    await user.type(amount(2), '3');
    await pageBecomes(() => expect(price(2)).not.toHaveValue(''));
    await book(user);
    await confirmation('Purchased: 1 ml Milk, 3 ml Milk');
    expect((await booked(server)).lines).toMatchObject([{ productBarcodeId: 11, unit: '3' }, { productBarcodeId: 11, unit: '3' }]);
  });

  it('FM-P-4: a unit the user has chosen is not replaced: the package is another entry, and that is said', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.selectOptions(unit(), 'ml');
    await scan(user, PACKAGE);
    await said('The scanned code 4001234567893 was added as entry 2.');
    expect(unit()).toHaveDisplayValue('ml');
    expect(amount()).toHaveValue('');
    expect(unit(2)).toHaveDisplayValue('Package (pack)');
    expect(entry(1).queryByText(/^Package 4/)).toBeNull();
    await press(user, 'Remove entry 1');
    await priced('1.19');
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    expect((await booked(server)).lines).toMatchObject([{ productBarcodeId: 11, amount: 1, unit: '4' }]);
  });

  it('W19.5: a unit changed after the scan is that of the user: a further package is another entry', async () => {
    const { user } = await scanned();
    await user.selectOptions(unit(), 'ml');
    await scan(user, PACKAGE);
    await said('was added as entry 2');
    expect([amount(), amount(2)].map((field) => (field as HTMLInputElement).value)).toEqual(['1', '1']);
    expect([unit(), unit(2)].map((field) => (field as HTMLInputElement).value)).toEqual(['3', '4']);
  });

  it('W19.5: an entry of another package takes none, even without an amount', async () => {
    const { user } = await scanned((state) => state.barcodes.push({ id: 12, productId: 1, code: '4009876543210', content: 500 }));
    await press(user, 'Another entry');
    await scan(user, '4009876543210');
    await said('The scanned code 4009876543210 was added as entry 3.');
    expect(entry(2).getByText('Package 4001234567893 (1,000 ml)')).toBeInTheDocument();
    expect(entry(3).getByText('Package 4009876543210 (500 ml)')).toBeInTheDocument();
    expect(amount(2)).toHaveValue('');
  });

  it('D40: only a purchase unit that counts packages is one: else the content of the package is entered', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (state) => {
      state.details[1] = { ...state.details[1], purchaseUnit: state.details[1]?.stockUnit };
    } });
    await scan(user, PACKAGE);
    await pageBecomes(() => expect(amount()).toHaveValue('1000'));
    expect(unit()).toHaveDisplayValue('ml');
  });

  const TRAY = '4005555555550';
  /** Milk also comes in trays of 12 packages; the backend keeps no conversion for a content in the purchase unit. */
  const withTray = (state: BookingState) => state.barcodes.push({ id: 13, productId: 1, code: TRAY, inPurchaseUnit: { amount: 12, unit: PACK } });

  it.each([[1, 12, '12,000'], [2, 24, '24,000']])('W19.4, FM-P-4, D40: a tray of 12 packages scanned %i time(s) is %i packages', async (times, packs, inStock) => {
    const { user, server } = await renderBooking(PAGE, { arrange: withTray });
    for (let count = 1; count <= times; count += 1) {
      await scan(user, TRAY);
      await pageBecomes(() => expect(amount()).toHaveValue(String(12 * count)));
    }
    expect(entries()).toHaveLength(1);
    expect(unit()).toHaveDisplayValue('Package (pack)');
    await said(`Goes into the stock as ${inStock} ml`);
    await proposed();
    await book(user);
    await confirmation(`Purchased: ${packs} pack Milk`);
    expect((await booked(server)).lines).toEqual([expect.objectContaining({ productId: 1, productBarcodeId: 13, amount: packs, unit: '4' })]);
  });

  it('W19.4, FM-P-4: a content in another unit stays one purchase unit, which the server converts; a second one is one more', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      state.details[2] = { ...state.details[2], purchaseUnit: PACK };
      state.barcodes.push({ id: 12, productId: 2, code: 'FLOUR-500', content: 500 });
    } });
    await scan(user, 'FLOUR-500');
    await pageBecomes(() => expect(amount()).toHaveValue('1'));
    await scan(user, 'FLOUR-500');
    await pageBecomes(() => expect(amount()).toHaveValue('2'));
    await said('Goes into the stock as 1,000 g');
    await proposed();
    await book(user);
    await confirmation('Purchased: 2 pack Flour');
    expect((await booked(server)).lines).toEqual([expect.objectContaining({ productId: 2, productBarcodeId: 12, amount: 2, unit: '4' })]);
  });

  it('W19.4, FM-P-4: a barcode without a content is one purchase unit', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => state.barcodes.push({ id: 14, productId: 1, code: TRAY }) });
    await scan(user, TRAY);
    await pageBecomes(() => expect(amount()).toHaveValue('1'));
    await said('Goes into the stock as 1,000 ml');
    await proposed();
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    expect((await booked(server)).lines).toEqual([expect.objectContaining({ productBarcodeId: 14, amount: 1, unit: '4' })]);
  });

  it('W19.4, FM-U-5: a tray in a unit that cannot be entered is shown as it is and never booked; the user enters the amount in one that can', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      state.details[2] = { ...state.details[2], purchaseUnit: PACK }; // no conversion to gram
      state.barcodes.push({ id: 13, productId: 2, code: TRAY, inPurchaseUnit: { amount: 12, unit: PACK } });
    } });
    await scan(user, TRAY);
    await pageBecomes(() => expect(amount()).toHaveValue('12'));
    await book(user);
    await pageBecomes(() => expect(unit()).toBeInvalid());
    expect(bookingsTo(server, PURCHASES)).toHaveLength(0);
    await user.selectOptions(unit(), 'g');
    await user.clear(amount());
    await user.type(amount(), '6000');
    await said('Goes into the stock as 6,000 g');
    await proposed();
    await book(user);
    await confirmation('Purchased: 6,000 g Flour');
    expect((await booked(server)).lines).toEqual([expect.objectContaining({ productId: 2, productBarcodeId: 13, amount: 6000, unit: '1' })]);
  });

  const KILOGRAM: UnitRef = { id: 9, name: 'Kilogram', namePlural: 'Kilograms', abbreviation: 'kg', decimals: 3, kind: 'WEIGHT' };
  const UNITS_OF_FLOUR = '/api/v1/products/2/units';

  it.each<[string, () => Response]>([
    ['the barcode has no conversion', () => jsonResponse([GRAM])],
    ['the units could not be read', () => problem(500, 'INTERNAL_ERROR')],
  ])('W19.4, FM-U-5: a content in another unit than the package unit, which cannot be entered, is entered itself: %s', async (_why, unitsOfFlour) => {
    const { user } = await renderBooking(PAGE, { arrange: (state, server) => {
      state.details[2] = { ...state.details[2], purchaseUnit: PACK };
      state.barcodes.push({ id: 12, productId: 2, code: 'FLOUR-500', content: 500 });
      server.on('GET', UNITS_OF_FLOUR, unitsOfFlour);
    } });
    await scan(user, 'FLOUR-500');
    await pageBecomes(() => expect(amount()).toHaveValue('500'));
    expect(unit()).toHaveDisplayValue('g');
  });

  it('W19.4, D40: of a product bought by the kilogram a package of 500 g is 500 g, not one kilogram', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (state, server) => {
      state.details[2] = { ...state.details[2], purchaseUnit: KILOGRAM };
      state.barcodes.push({ id: 12, productId: 2, code: 'FLOUR-500', content: 500 });
      server.on('GET', UNITS_OF_FLOUR, () => jsonResponse([GRAM, KILOGRAM]));
    } });
    await scan(user, 'FLOUR-500');
    await pageBecomes(() => expect(amount()).toHaveValue('500'));
    expect(unit()).toHaveDisplayValue('g');
  });

  it('W19.5: a further scan waits until the first package is in its entry', async () => {
    let requests = 0;
    const held = holdAnswers('GET', UNITS_OF_MILK, (request) => {
      requests += isOfPackage(request) ? 1 : 0;
      return requests === 1;
    });
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => held.before(fake) });
    await scan(user, PACKAGE);
    await onPage(() => screen.queryByText('Milk', { selector: 'strong' }));
    await pageBecomes(() => expect(requests).toBe(1));
    await scan(user, PACKAGE);
    await settle();
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(1);
    held.open();
    await said('The scanned code 4001234567893 is one more package in entry 1.');
    expect(amount()).toHaveValue('2');
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(2);
  });

  /** Milk by the scan of its package, which the server has not described yet; the user goes on and enters 3. */
  async function describedLate(arrange: (state: BookingState, server: FakeServer) => void = () => undefined) {
    const held = holdAnswers('GET', UNITS_OF_MILK, isOfPackage);
    const page = await renderBooking(PAGE, { arrange: (state, fake) => {
      arrange(state, fake);
      held.before(fake);
    } });
    await scan(page.user, PACKAGE);
    await onPage(() => screen.queryByText('Milk', { selector: 'strong' }));
    await proposed();
    await page.user.type(amount(), '3');
    await priced('3.57');
    return { ...page, describe: () => held.open() };
  }

  it('W19.5, FM-P-4: an amount typed before the server has described the first package is one of that package, and that is said', async () => {
    const { user, server, describe: open } = await describedLate();
    open();
    await said('Entry 1 is of the scanned package 4001234567893. The amount you entered stays.');
    expect(entries()).toHaveLength(1);
    expect(amount()).toHaveValue('3');
    await said('Proposed from the last price of this package');
    await book(user);
    await confirmation('Purchased: 3 pack Milk');
    expect((await booked(server)).lines).toMatchObject([{ productBarcodeId: 11, amount: 3, unit: '4' }]);
  });

  it('W19.5, FM-BK-6: a first package described only after a refused booking is not taken, and that is said', async () => {
    let refusals = 1;
    const { user, server, describe: open } = await describedLate((_state, fake) => {
      const answer = fake.handlerFor('POST', PURCHASES);
      fake.on('POST', PURCHASES, (request) => (isBooking(request) && refusals-- > 0 ? problem(409, 'CONCURRENT_MODIFICATION') : answer(request)));
    });
    await book(user);
    await said('The stock has changed in the meantime.');
    open();
    await said('The scanned package 4001234567893 was not used: the booking was sent before the details of the package had arrived.');
    expect([entries().length, (amount() as HTMLInputElement).value]).toEqual([1, '3']);
    expect(entry(1).queryByText(/^Package 4/)).toBeNull();
    await book(user);
    await confirmation('Purchased: 3 pack Milk');
    expect((await booked(server)).lines[0]).not.toHaveProperty('productBarcodeId');
  });

  it('W19.5, FM-BK-6: a package scanned while the proposals are checked is not taken, and that is said', async () => {
    let previewsHeld: HeldRequests | undefined;
    const { user } = await scanned((state, fake) => {
      state.details[1] = { ...state.details[1], dueDaysAfterFreezing: 90 };
      previewsHeld = holdBookings(fake, PURCHASES, 'preview');
    });
    await priced('1.19');
    previewsHeld?.arm();
    await user.selectOptions(location(), 'Freezer');
    await book(user);
    await pageBecomes(() => expect(previewsHeld?.waiting.length).toBeGreaterThan(0));
    await scan(user, PACKAGE);
    await said('The scanned code 4001234567893 was not used because a booking was just being sent. Please scan it again.');
    previewsHeld?.waiting.forEach((answer) => answer());
    await said('Changed: Due date');
    await said('was not used because a booking was just being sent');
    expect(amount()).toHaveValue('1');
  });

  it('W19.5: a package scanned while the purchase is sent is still said to be unused when that is booked', async () => {
    let sending: HeldRequests | undefined;
    const { user } = await scanned((_state, fake) => {
      sending = holdBookings(fake, PURCHASES, 'booking');
    });
    await priced('1.19');
    sending?.arm();
    await book(user);
    await pageBecomes(() => expect(sending?.waiting).toHaveLength(1));
    await scan(user, PACKAGE);
    await said('was not used because a booking was just being sent');
    sending?.waiting[0]?.();
    await confirmation('Purchased: 1 pack Milk');
    await pageBecomes(() => expect(entries()).toHaveLength(0));
    expect(screen.getByText(/was not used because a booking was just being sent/)).toBeInTheDocument();
  });

  it('W19.5: scans are taken one after another, in the order in which they were read', async () => {
    const held = holdAnswers('GET', SCAN_PATH, ({ url }) => url.includes('FLOUR'));
    const { user, server } = await scanned((_state, fake) => held.before(fake));
    await scan(user, 'FLOUR-500');
    await scan(user, PACKAGE);
    await settle();
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(2); // the one the product was found with, and FLOUR-500
    held.open();
    await said('The scanned code 4001234567893 is one more package in entry 1.');
  });

  it('W19.5: a package the server describes only after the booking was sent is not taken', async () => {
    const held = holdAnswers('GET', UNITS_OF_MILK, isOfPackage);
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => held.before(fake) });
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '1');
    await priced('1.19');
    await scan(user, PACKAGE);
    await pageBecomes(() => expect(server.requestsTo('GET', UNITS_OF_MILK).filter(isOfPackage)).toHaveLength(1));
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    held.open();
    await said('The scanned code 4001234567893 was not used');
  });

  it('FM-BK-6: a package described after a lost answer does not change what is repeated', async () => {
    const held = holdAnswers('GET', UNITS_OF_MILK, isOfPackage);
    const { user, server, state } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      held.before(fake);
      loseAnswers(fake, PURCHASES);
    } });
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '1');
    await priced('1.19');
    await scan(user, PACKAGE);
    await pageBecomes(() => expect(server.requestsTo('GET', UNITS_OF_MILK).filter(isOfPackage)).toHaveLength(1));
    await book(user);
    await said('Nobody knows whether this was booked.');
    held.open();
    await said('The scanned code 4001234567893 was not used');
    expect(entries()).toHaveLength(1);
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-P-4: a barcode deleted meanwhile is said at its entry, which can do without the package', async () => {
    const { user, server, state } = await scanned();
    await priced('1.19');
    expect(entry(1).getByText('Package 4001234567893 (1,000 ml)')).toBeInTheDocument();
    const remove = entry(1).getByRole('button', { name: 'Not this package' });
    state.barcodes.splice(0);
    await book(user);
    await pageBecomes(() => expect(remove).toHaveFocus());
    expect(remove).toHaveAccessibleDescription(/^Package 4001234567893 \(1,000\sml\) There is no such record/);
    await user.click(remove);
    expect(amount()).toHaveFocus();
    expect(amount()).toHaveValue('1');
    expect(entry(1).queryByRole('button', { name: 'Not this package' })).toBeNull();
    await pageBecomes(() => expect(unit()).toHaveAccessibleDescription('Proposed'));
    await priced('1.19');
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    expect((await booked(server)).lines[0]).not.toHaveProperty('productBarcodeId');
  });

  it('FM-P-4: a unit the user has chosen stays when the package is taken off', async () => {
    const { user } = await scanned();
    await user.selectOptions(unit(), 'ml');
    await user.click(entry(1).getByRole('button', { name: 'Not this package' }));
    await said('Goes into the stock as 1 ml');
    expect(unit()).toHaveDisplayValue('ml');
  });

  it('W04.4, FM-QR-2: the camera reads a further package as the hand scanner does', async () => {
    const camera = installFakeCamera();
    const { user } = await scanned();
    camera.sees([]);
    await press(user, 'Scan with camera');
    const dialog = await onPage(() => screen.queryByRole('dialog', { name: 'Scan with the camera' }));
    camera.sees([PACKAGE]);
    await removed(dialog);
    await said('is one more package in entry 1');
    expect(amount()).toHaveValue('2');
  });

  it.each([
    ['the package of another product', 'FLOUR-500', 'The scanned code FLOUR-500 was not used because this booking has already been filled in.'],
    ['an unknown barcode', '99999999', 'No product has the barcode 99999999.'],
    ['the label of the same product', 'grocman:p:1', 'Milk is already the product of this purchase.'],
    ['the label of an unknown product', 'grocman:p:99', 'label'],
  ])('W00.4: %s replaces no input, and that is said', async (_name, code, text) => {
    const { user } = await scanned((_state, server) => {
      const answer = server.handlerFor('GET', SCAN_PATH);
      server.on('GET', SCAN_PATH, (request) => (new URL(request.url).searchParams.get('code') === 'FLOUR-500'
        ? answer(new Request('http://localhost/api/v1/scan?code=grocman:p:2')) : answer(request)));
    });
    await scan(user, code);
    await said(text);
    expect(amount()).toHaveValue('1');
    expect(entries()).toHaveLength(1);
  });

  it('W00.4: another product while nothing is entered is the product then', async () => {
    const { user } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await scan(user, 'grocman:p:2');
    await onPage(() => screen.queryByText('Flour', { selector: 'strong' }));
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Pantry'));
  });

  it('W00.4: a scan the server cannot answer is said and can be repeated', async () => {
    let isDown = false;
    const { user } = await scanned((_state, server) => {
      const answer = server.handlerFor('GET', SCAN_PATH);
      server.on('GET', SCAN_PATH, (request) => (isDown ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    });
    isDown = true;
    await scan(user, PACKAGE);
    await said('The search failed. Please try again.');
    isDown = false;
    await scan(user, PACKAGE);
    await pageBecomes(() => expect(amount()).toHaveValue('2'));
  });

  it('W19.5: a scan answered only after the booking was sent changes nothing', async () => {
    const held = holdAnswers('GET', SCAN_PATH, ({ url }) => url.includes(PACKAGE));
    const { user } = await renderBooking(PAGE, { arrange: (_state, server) => held.before(server) });
    await findProduct(user, 'Flour');
    await proposed();
    await user.type(amount(), '5');
    await pageBecomes(() => expect(price()).not.toHaveValue(''));
    await scan(user, PACKAGE);
    await book(user);
    await confirmation('Purchased: 5 g Flour');
    held.open();
    await said('was not used');
    expect(screen.getByRole('searchbox')).toBeInTheDocument();
  });
});

describe('sending and leaving (FM-BK-6, Q-UX-1)', () => {
  it('FM-BK-6: a lost answer, then the same again: bought once; proposals do not change what was sent', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    loseAnswers(server, PURCHASES);
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '1');
    await pageBecomes(() => expect(price()).toHaveValue('1.19'));
    state.prices.unshift({ productId: 1, date: '2026-12-26', perUnit: 0.002 });
    await book(user);
    await said('Nobody knows whether this was booked.');
    expect(price()).toHaveValue('1.19');
    await book(user);
    await confirmation('Purchased: 1 pack Milk');
    const [first, second] = bookingsTo(server, PURCHASES);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(state.transactions).toHaveLength(1);
  });

  it('W00.7: with an amount leaving asks; "cancel" after "discard" starts anew', async () => {
    const { user } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '1');
    await press(user, 'Cancel');
    await user.click(within(await onPage(() => screen.queryByRole('alertdialog'))).getByRole('button', { name: /Discard/ }));
    await onPage(() => screen.queryByRole('searchbox'));
    await user.type(await onPage(() => document.activeElement?.closest<HTMLElement>('[type="search"]') ?? null), 'Flour{Enter}');
    await onPage(() => screen.queryByText('Flour', { selector: 'strong' }));
    expect(amount()).toHaveValue('');
  });

  it('W07.2: locations that cannot be read are said, the proposed one can be booked nevertheless; "try again" leads to the field', async () => {
    let isDown = true;
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      const answer = fake.handlerFor('GET', LOCATIONS_PATH);
      fake.on('GET', LOCATIONS_PATH, (request) => (isDown && !request.url.endsWith('?size=200') ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await findProduct(user, 'Milk');
    await said('The locations could not be loaded.');
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Fridge'));
    isDown = false;
    await press(user, 'Try again');
    await pageBecomes(() => expect(location()).toHaveFocus());
    expect(within(location()).getAllByRole('option').map(({ textContent }) => textContent)).toEqual(['Please choose', 'Fridge', 'Freezer', 'Pantry']);
    expect(previews(server).length).toBeGreaterThan(0);
  });

  it('FM-L-1: a location the server refuses is read again and named as inactive', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (_state, server) => {
      const [locations, purchases] = [server.handlerFor('GET', LOCATIONS_PATH), server.handlerFor('POST', PURCHASES)];
      let isInactive = false;
      server.on('GET', LOCATIONS_PATH, async (request) => {
        const answer = await (await locations(request)).json() as { content: { id: number; active: boolean }[] };
        return Response.json({ ...answer, content: answer.content.map((one) => (one.id === 2 && isInactive ? { ...one, active: false } : one)) });
      });
      server.on('POST', PURCHASES, (request) => {
        if (!isBooking(request)) {
          return purchases(request);
        }
        isInactive = true;
        return invalid({ field: 'lines[0].locationId', code: 'REFERENCE_INACTIVE' });
      });
    } });
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '1');
    await user.selectOptions(location(), 'Freezer');
    await said('Goes into the stock as 1,000 ml');
    await book(user);
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Freezer (inactive)'));
    await user.selectOptions(location(), 'Pantry');
    expect(within(location()).queryByRole('option', { name: /Freezer/ })).toBeNull();
  });
});

describe('from the stock page (W03.6, W03.3)', () => {
  it('W03.6: "book stock" opens the purchase; the list shows what was bought, and "undo" takes it back', async () => {
    const { user, server, booking } = await renderStockForBooking();
    await press(user, 'Book stock');
    const dialog = await openedDialog('Purchase');
    await user.type(within(dialog).getByRole('searchbox'), 'Flour{Enter}');
    await onPage(() => within(dialog).queryByText('Flour', { selector: 'strong' }));
    await pageBecomes(() => expect(amount()).toHaveFocus());
    await proposed();
    await user.type(amount(), '750');
    await pageBecomes(() => expect(price()).not.toHaveValue(''));
    await user.click(within(dialog).getByRole('button', { name: 'Book purchase' }));
    await removed(dialog);
    const notice = await confirmation('Purchased: 750 g Flour');
    await onPage(() => screen.queryByText((_, element) => element?.tagName === 'TD' && plain(element.textContent).startsWith('2,250 g')));
    await pageBecomes(() => expect(screen.getByRole('button', { name: 'Book stock' })).toHaveFocus());
    await user.click(within(notice).getByRole('button', { name: /Undo/ }));
    await pageBecomes(() => expect(booking.transactions).toHaveLength(2));
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1);
    expect(booking.stock.products[1]?.entries).toHaveLength(2);
  });

  it('W19.5, FM-QR-2: a scan does not replace the product the purchase was opened for', async () => {
    const { user } = await renderStockForBooking();
    void openBooking({ kind: 'purchase', product: { id: 1, name: 'Milk', kind: 'FOOD', stockUnit: MILLILITRE } });
    const dialog = await openedDialog('Purchase');
    await proposed();
    await scan(user, 'grocman:p:2');
    await said('The scanned code grocman:p:2 was not used because this booking was opened for one product.');
    expect(within(dialog).getByText('Milk', { selector: 'strong' })).toBeInTheDocument();
  });

  it('W19.5: another product can be chosen in the dialog', async () => {
    const { user } = await renderStockForBooking();
    await press(user, 'Book stock');
    const dialog = await openedDialog('Purchase');
    await user.type(within(dialog).getByRole('searchbox'), 'Flour{Enter}');
    await onPage(() => within(dialog).queryByText('Flour', { selector: 'strong' }));
    await user.type(await chooseAnother(user), 'Milk{Enter}');
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Fridge'));
  });
});

describe('German (Q-I18N)', () => {
  it('Q-I18N, W19.5, D62: numbers, dates and prices of the language', async () => {
    const { user } = await renderBooking(PAGE, { german: true });
    await findProduct(user, 'Milk');
    const field = () => screen.getByRole('textbox', { name: 'Menge' });
    await pageBecomes(() => expect(screen.getByRole('combobox', { name: 'Lagerort' })).toHaveDisplayValue('Fridge'));
    await user.type(field(), '1,5');
    await said('Kommt als 1.500 ml in den Bestand');
    const cost = screen.getByRole('textbox', { name: 'Preis der ganzen Menge (EUR)' });
    await pageBecomes(() => expect(cost).toHaveValue('1,785'));
    expect(cost).toHaveAccessibleDescription('Vorschlag aus dem Preis vom 14.12.2026 bei ALDI');
    await user.clear(cost);
    await user.type(cost, '1,5');
    await said('Kommt als 1.500 ml in den Bestand, 0,001 € je ml');
    await press(user, 'Weiterer Satz');
    await onPage(() => screen.queryByRole('button', { name: 'Satz 2 entfernen' }));
    await press(user, 'Satz 2 entfernen');
    await press(user, 'Einkauf buchen');
    await confirmation('Eingebucht: 1,5 pack Milk');
  });
});
