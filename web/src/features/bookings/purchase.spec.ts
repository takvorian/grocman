import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { chooseAnother, confirmation, findProduct, openedDialog, renderBooking, renderStockForBooking } from '@/test/booking/bookingPages';
import { bookingsTo, isBooking, loseAnswers, reversalOf, type BookingState } from '@/test/booking/bookingServer';
import { PURCHASES } from '@/test/booking/stockInServer';
import { onPage, pageBecomes, removed } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { SCAN_PATH } from '@/test/labels/labelsServer';
import { LOCATIONS_PATH } from '@/test/locations/locationsServer';
import { invalid, problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, plain, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { named } from '@/test/stock/stockPages';

const PAGE = '/bookings/purchase';
const PACKAGE = '4001234567893';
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
    expect(await booked(server)).toEqual({ keyId: 98, useDefaults: false, lines: [{ productId: 1, amount: 2, unit: '4', locationId: 1, storeId: 1,
      purchasedOn: '2026-12-26', dueDate: '2027-01-02', chillFrom: '2026-12-31', price: 2.38 }] });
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
    expect(await booked(server)).toEqual({ keyId: 99, note: 'market', useDefaults: false, lines: [{ productId: 2, amount: 500, unit: '1', locationId: 1,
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

  it('W19.5: booked right after the last key, it is what the server proposes for this input, asked once more', async () => {
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Flour');
    await proposed();
    await user.type(amount(), '5');
    await user.selectOptions(location(), 'Freezer');
    await book(user);
    await confirmation('Purchased: 5 g Flour');
    expect((await booked(server)).lines).toEqual([expect.objectContaining({ locationId: 2, unit: '1', dueDate: '2027-06-24' })]);
    expect((await booked(server)).lines[0]).not.toHaveProperty('price'); // never one that was not seen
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
    const { user, server } = await renderBooking(PAGE);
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
    expect(await booked(server)).toMatchObject({ useDefaults: false });
    expect((await booked(server)).lines[0]).not.toHaveProperty('dueDate');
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
    const { user } = await renderBooking(PAGE, { arrange: (state) => {
      state.details[2] = { ...state.details[2], consumeUnit: { id: 5, name: 'pcs', namePlural: 'pcs', abbreviation: 'pcs', decimals: 0 } };
    } });
    await findProduct(user, 'Flour');
    await proposed();
    await user.type(amount(), '5');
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

describe('several entries (W19.5)', () => {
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
    const { user, server } = await renderBooking(PAGE);
    await findProduct(user, 'Milk');
    await proposed();
    await user.type(amount(), '2');
    await press(user, 'Another entry');
    await user.type(amount(2), '4');
    await user.selectOptions(location(2), 'Pantry');
    await pageBecomes(() => expect(price(2)).toHaveValue('4.76'));
    await press(user, 'Remove entry 1');
    await pageBecomes(() => expect(entries()).toHaveLength(1));
    expect(amount()).toHaveValue('4');
    expect(amount()).toHaveFocus();
    expect(price()).toHaveValue('4.76');
    await book(user);
    await confirmation('Purchased: 4 pack Milk');
    expect((await booked(server)).lines).toMatchObject([{ amount: 4, locationId: 3 }]);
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
    await book(user);
    await confirmation('Purchased: 1 ml Milk, 3 ml Milk');
    expect((await booked(server)).lines).toMatchObject([{ productBarcodeId: 11, unit: '3' }, { productBarcodeId: 11, unit: '3' }]);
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
