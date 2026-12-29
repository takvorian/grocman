import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { StockEntryResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import {
  changeAndChangeBack, chooseProduct, chooseWithKeys, confirmation, deactivate, discardInput, effectOf, entryRadios,
  expectRepetition, openFromButton, pressButton, renderBooking, renderEntries, renderStockForBooking, said, tabTo,
} from '@/test/booking/bookingPages';
import { bookingsTo, ENTRIES, entriesOf, isBooking, loseAnswers, reversalOf, type BookingState } from '@/test/booking/bookingServer';
import { entryPath, TRANSFERS } from '@/test/booking/entryServer';
import { holdBookings, type HeldRequests } from '@/test/booking/heldBookings';
import { onPage, pageBecomes, removed } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { LOCATIONS_PATH } from '@/test/locations/locationsServer';
import { problem } from '@/test/masterData/masterDataServer';
import { sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { READER } from '@/test/stock/stockPages';
import { STOCK_PATH } from '@/test/stock/stockServer';

const PAGE = '/bookings/transfer';
const keys = simulateKeys();
const FLOUR = 'Flour, 1,250 g, Pantry, purchased 12/01/2026';
const whole = () => screen.getByRole('checkbox', { name: 'Move the whole entry' });
const amount = () => screen.getByRole('textbox', { name: 'Amount' });
const target = () => screen.getByRole('combobox', { name: 'New location' });
const due = () => screen.getByLabelText('Due date');
const freezeAnyway = () => screen.queryByRole('checkbox', { name: 'Freeze it anyway' });
const effect = () => effectOf('What moving changes');
const book = (user: User) => user.click(within(screen.queryByRole('dialog') ?? document.body).getByRole('button', { name: 'Move' }));
const booked = async (server: FakeServer) => sent(bookingsTo(server, TRANSFERS).at(-1));
/** Flour lasts for 90 days when frozen; only the entry in the pantry is there. */
const oneFlour = (more: Partial<BookingState['details'][number]> = {}) => (state: BookingState): void => {
  state.details[2] = { ...state.details[2], dueDaysAfterFreezing: 90, ...more };
  const flour = state.stock.products[1];
  flour?.entries.splice(0, flour.entries.length, ...flour.entries.filter(({ entry }) => entry.id === 103));
};

/** It goes on: Vue takes an event for older than a handler added within the same millisecond. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('the transfer (W20.1, FM-BK-11, FM-BK-12)', () => {
  it('W20.1, W00.2: product, entry and target; the due date the server proposes for the freezer is booked as shown', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    expect(screen.getByRole('heading', { level: 1, name: 'Transfer' })).toBeInTheDocument();
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(entryRadios()[0]).toBeChecked());
    expect(entryRadios()[0]).toHaveFocus();
    expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(0); // without a target there is nothing to ask
    await user.selectOptions(target(), 'Freezer');
    await pageBecomes(() => expect(due()).toHaveValue('2027-03-26'));
    expect(due()).toHaveAccessibleDescription('Proposed');
    expect(effect()).toEqual(['Moves the whole entry: 1,250 g', 'Moves it from Pantry to Freezer', 'It is frozen by this', 'Due date: none before, 03/26/2027 afterwards']);
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(await booked(server)).toEqual({ useDefaults: false, lines: [{ stockEntryId: 103, version: 3, locationId: 2, dueDate: '2027-03-26' }] });
    expect(state.stock.products[1]?.entries[0]?.entry).toMatchObject({ location: { id: 2 }, frozenOn: '2026-12-26' });
    expect(screen.getByRole('searchbox')).toHaveFocus();
  });

  it('FM-BK-11: a part becomes an entry of its own; what stays is said; head and time are booked', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.click(whole());
    await user.type(amount(), '250');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves 250 g, which becomes an entry of its own; 1,000 g stays in: Pantry');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Key' }), 'Tidying up');
    await user.type(screen.getByRole('textbox', { name: 'Note' }), ' for bread ');
    await user.type(screen.getByLabelText('Time'), '2026-12-25T18:30');
    await book(user);
    await confirmation('Moved: 250 g Flour');
    expect(await booked(server)).toEqual({ useDefaults: false, keyId: 88, note: 'for bread', occurredAt: '2026-12-25T17:30:00.000Z',
      lines: [{ stockEntryId: 103, version: 3, amount: 250, unit: '1', locationId: 1 }] });
    expect(state.stock.products[1]?.entries.map(({ entry }) => [entry.stockAmount.amount, entry.location.name])).toEqual([[1000, 'Pantry'], [250, 'Fridge']]);
  });

  it('W20.1, D57: a due date of the user is booked; an emptied one leaves that of the entry, and the effect says what is booked', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      oneFlour()(state);
      Object.assign(state.stock.products[1]?.entries[0]?.entry ?? {}, { dueDate: '2027-06-01' });
    } });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Freezer');
    await pageBecomes(() => expect(due()).toHaveValue('2027-03-26'));
    await user.clear(due());
    await user.type(due(), '2027-02-01');
    await said('Due date: 06/01/2027 before, 02/01/2027 afterwards');
    await user.clear(due());
    expect(due()).toHaveAccessibleDescription('Empty: the entry keeps its due date');
    await pageBecomes(() => expect(effect()).toEqual(['Moves the whole entry: 1,250 g', 'Moves it from Pantry to Freezer', 'It is frozen by this']));
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(await booked(server)).toEqual({ useDefaults: false, lines: [{ stockEntryId: 103, version: 3, locationId: 2 }] });
  });

  it('FM-CH-3: whether it is chilled at the new location is said for stock that has a day to chill from', async () => {
    const { user } = await renderBooking(PAGE);
    await chooseProduct(user, 'Flour');
    await user.click(screen.getByRole('radio', { name: /Fridge/ })); // to be chilled from 12/20/2026
    await user.selectOptions(target(), 'Freezer');
    await said('It is frozen by this');
    await said('It is chilled there, so "chill from" does not matter while it is there');
    await user.selectOptions(target(), 'Pantry');
    await said('It is not chilled there: it is to be chilled from 12/20/2026');
  });

  it('FM-BK-12: out of the freezer it is thawed, with the due date proposed for that', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (state) => {
      state.details[7] = { ...state.details[7], dueDaysAfterThawing: 2 };
    } });
    await chooseProduct(user, 'Stew');
    await user.selectOptions(target(), 'Fridge');
    await said('It is thawed by this');
    expect(due()).toHaveValue('2026-12-28');
  });

  it('FM-BK-12: what is not meant for freezing needs the confirmation, which another location takes back', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour({ freezable: false }) });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Freezer');
    await pageBecomes(() => expect(freezeAnyway()).toBeInTheDocument());
    await book(user);
    expect(freezeAnyway()).toBeInvalid();
    expect(freezeAnyway()).toHaveFocus();
    await user.click(freezeAnyway() as HTMLElement);
    await user.selectOptions(target(), 'Fridge');
    expect(freezeAnyway()).toBeNull();
    await user.selectOptions(target(), 'Freezer');
    await pageBecomes(() => expect(freezeAnyway()).not.toBeChecked());
    await user.click(freezeAnyway() as HTMLElement);
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(await booked(server)).toMatchObject({ lines: [{ locationId: 2, confirmNotFreezable: true }] });
  });

  it('D35: a product that never expires has no due date here', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour({ neverExpires: true }) });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Freezer');
    await said('It is frozen by this');
    expect(screen.queryByLabelText('Due date')).toBeNull();
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(await booked(server)).toEqual({ useDefaults: false, lines: [{ stockEntryId: 103, version: 3, locationId: 2 }] });
  });
});

describe('what is refused (FM-BK-11, D57)', () => {
  it('W20.1: without entry and target nothing is sent, the first missing field has the focus', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await book(user);
    expect(screen.getByRole('radiogroup', { name: 'Stock entry' })).toHaveAttribute('aria-invalid', 'true');
    expect(target()).toBeInvalid();
    expect(entryRadios()[0]).toHaveFocus();
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(0);
  });

  it('FM-BK-11: the location it is at is refused, before booking and at the field', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Pantry');
    await said('The stock is already at this location.');
    await book(user);
    await pageBecomes(() => expect(target()).toBeInvalid());
    expect(target()).toHaveAccessibleDescription(/already at this location/);
    expect(target()).toHaveFocus();
    expect(server.requestsTo('POST', TRANSFERS).length).toBeGreaterThan(0);
  });

  it('FM-L-1: a location deactivated meanwhile is refused at its field; the locations are read again and show it', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    deactivate(server, LOCATIONS_PATH, 1);
    await book(user);
    await pageBecomes(() => expect(target()).toBeInvalid());
    expect(target()).toHaveFocus();
    await pageBecomes(() => expect(target()).toHaveDisplayValue('Fridge (inactive)'));
    expect(state.transactions).toHaveLength(0);
  });

  it('FM-BK-11: more than the entry holds: said before booking, the available amount can be taken', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.click(whole());
    await user.type(amount(), '2000');
    await user.selectOptions(target(), 'Fridge');
    await said('There is not that much left in this stock entry.');
    await book(user);
    await pageBecomes(() => expect(amount()).toBeInvalid());
    await pressButton(user, 'Use the available amount (1,250 g)');
    expect(amount()).toHaveValue('1250');
    expect(amount()).toHaveFocus();
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(await booked(server)).toMatchObject({ lines: [{ amount: 1250, unit: '1' }] });
  });

  it('D57: an entry used up meanwhile is refused, the choice read again, and the focus stays in the form', async () => {
    const { user, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    const [of] = state.stock.products.slice(1, 2);
    of?.entries.splice(0).forEach((entry) => state.closed.set(entry.entry.id, { of, entry }));
    await book(user);
    await said('This stock entry');
    await pageBecomes(() => expect(screen.queryByRole('radiogroup', { name: 'Stock entry' })).toBeNull());
    expect(document.body).not.toHaveFocus();
    expect(state.transactions).toHaveLength(0);
  });
});

describe('proposals and lost answers (FM-BK-6, D54, D66)', () => {
  it('D66: pressed right after a change: the due date nobody has seen is shown and named first', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    await user.selectOptions(target(), 'Freezer');
    await book(user);
    await said('Please check them and book again. Changed: Due date.');
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(0);
    await pageBecomes(() => expect(due()).toHaveValue('2027-03-26'));
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(await booked(server)).toMatchObject({ lines: [{ dueDate: '2027-03-26' }] });
  });

  it('D66: a preview the server cannot give is said, and can be asked for again; a second press books what is shown', async () => {
    let isDown = true;
    const { user, server } = await renderBooking(PAGE, { arrange: (state, fake) => {
      oneFlour()(state);
      const answer = fake.handlerFor('POST', TRANSFERS);
      fake.on('POST', TRANSFERS, (request) => (isDown ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('What would be booked could not be determined.');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(0);
    isDown = false;
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
  });

  it('D66: a preview that failed has shown nothing: the due date the server proposes at the press is shown and named first', async () => {
    let isDown = true;
    const { user, server } = await renderBooking(PAGE, { arrange: (state, fake) => {
      oneFlour()(state);
      const answer = fake.handlerFor('POST', TRANSFERS);
      fake.on('POST', TRANSFERS, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
    } });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Freezer');
    await said('What would be booked could not be determined.');
    isDown = false;
    await book(user);
    await said('Please check them and book again. Changed: Due date.');
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(0);
    await pageBecomes(() => expect(due()).toHaveValue('2027-03-26'));
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(await booked(server)).toMatchObject({ lines: [{ dueDate: '2027-03-26' }] });
  });

  it('W19: what was said of an input before is not shown while the server is asked', async () => {
    let previews: HeldRequests | undefined;
    const { user } = await renderBooking(PAGE, { arrange: (state, fake) => {
      oneFlour()(state);
      previews = holdBookings(fake, TRANSFERS, 'preview');
    } });
    await chooseProduct(user, 'Flour');
    previews?.arm();
    await user.selectOptions(target(), 'Fridge');
    await said('What would be booked is being determined.');
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    previews?.waiting[0]?.();
    await said('Moves the whole entry');
    await user.selectOptions(target(), 'Freezer');
    await pageBecomes(() => expect(effect()).toEqual([]));
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(2));
    previews?.waiting[1]?.();
    await said('It is frozen by this');
  });

  it('FM-BK-6, D54: a lost answer, then the same again: moved once, with the same key and body', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    loseAnswers(server, TRANSFERS);
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Freezer');
    await pageBecomes(() => expect(due()).toHaveValue('2027-03-26'));
    await book(user);
    await said('Nobody knows whether this was booked.');
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    const [first, second] = bookingsTo(server, TRANSFERS);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });

  it('D66, FM-BK-6: another input after a lost answer: a press that stops names the booking nobody knows about', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    loseAnswers(server, TRANSFERS);
    await chooseProduct(user, 'Flour');
    await user.click(whole());
    await user.type(amount(), '250');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves 250 g');
    await book(user);
    await said('Nobody knows whether this was booked.');
    await user.selectOptions(target(), 'Freezer');
    await book(user);
    await said('The server did not answer to an earlier booking of this form: nobody knows whether it was booked.');
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-11: the stock that changes while the form is open is asked about again', async () => {
    const { user, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry: 1,250 g');
    Object.assign(state.stock.products[1]?.entries[0]?.entry.stockAmount ?? {}, { amount: 900 });
    stockChanged();
    await said('Moves the whole entry: 900 g');
  });
});

describe('an entry somebody else changes (D59, D66)', () => {
  const flour = (state: BookingState) => state.stock.products[1]?.entries[0]?.entry as StockEntryResponse;
  const CHANGED = 'the stock entry has changed in the meantime';
  const REPEATS = 'If you book again without changing anything, it is not booked twice.';
  const MOVED = 'The stock entry has changed in the meantime. This is how it is now.';

  it('D59: a due date set by others is not booked back: said, shown, proposed anew, and booked by the next press', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    Object.assign(flour(state), { dueDate: '2027-02-03', version: flour(state).version + 1 });
    await book(user);
    await said(CHANGED);
    expect(state.transactions).toHaveLength(0);
    expect(document.body).not.toHaveTextContent('Reload it to see the current state'); // it is shown already
    expect(target()).toHaveDisplayValue('Fridge'); // input stays
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/02\/03\/2027/));
    await pageBecomes(() => expect(due()).toHaveValue('2027-02-03'));
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    const requests = bookingsTo(server, TRANSFERS);
    expect(await Promise.all(requests.map(sent))).toMatchObject([{ lines: [{ version: 3 }] }, { lines: [{ version: 4, dueDate: '2027-02-03' }] }]);
    expect(requests[1]?.headers.get('Idempotency-Key')).not.toBe(requests[0]?.headers.get('Idempotency-Key'));
    expect(server.requestsTo('GET', entryPath(103))).toHaveLength(0); // the version is enough: the entry is not read for a press
  });

  it('D54, D72: a lost answer: the repetition names the version sent at first, whatever the form shows by then', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: (household, fake) => {
      oneFlour()(household);
      loseAnswers(fake, TRANSFERS);
    } });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    await book(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent('Fridge'));
    expect(flour(state).version).toBe(4);
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    const [first, second] = bookingsTo(server, TRANSFERS);
    expect(await sent(second)).toEqual(await sent(first));
    expect(await sent(second)).toMatchObject({ lines: [{ version: 3 }] });
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(state.transactions).toHaveLength(1);
  });

  /** 250 g were moved, the answer is lost, and the form shows the entry as it is since. */
  async function lostPart() {
    const app = await renderBooking(PAGE, { arrange: (household, fake) => {
      oneFlour()(household);
      loseAnswers(fake, TRANSFERS);
    } });
    await chooseProduct(app.user, 'Flour');
    await app.user.click(whole());
    await app.user.type(amount(), '250');
    await app.user.selectOptions(target(), 'Fridge');
    await said('Moves 250 g');
    await book(app.user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/1,000\sg/));
    return app;
  }

  it('FM-BK-6, D54, D72: a lost answer, the input changed and changed back: the same request again, whatever version the form holds by then', async () => {
    const { user, server, state } = await lostPart();
    await changeAndChangeBack(user);
    await user.selectOptions(target(), 'Freezer');
    await user.selectOptions(target(), 'Fridge');
    await book(user);
    await confirmation('Moved: 250 g Flour');
    await expectRepetition(server, TRANSFERS);
    expect(await booked(server)).toMatchObject({ lines: [{ version: 3 }] });
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-6, D54: a proposal that has changed since makes it another booking, which is said before the press; exactly what was sent is a repetition again', async () => {
    const { user, server, state } = await lostPart();
    Object.assign(flour(state), { dueDate: '2027-02-03', version: 9 });
    stockChanged();
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/02\/03\/2027/));
    await said(REPEATS);
    const note = screen.getByRole('textbox', { name: 'Note' });
    await user.type(note, 'x');
    await pageBecomes(() => expect(due()).toHaveValue('2027-02-03'));
    await user.clear(note);
    await said('What you have entered now would be booked in addition.');
    expect(screen.queryByText(new RegExp(REPEATS))).toBeNull();
    await user.clear(due()); // as it was sent
    await said(REPEATS);
    expect(screen.queryByText(/would be booked in addition/)).toBeNull();
    await book(user);
    await confirmation('Moved: 250 g Flour');
    await expectRepetition(server, TRANSFERS);
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-6, D54: another entry after a lost answer is another booking', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    loseAnswers(server, TRANSFERS);
    await chooseProduct(user, 'Flour');
    await user.click(entryRadios()[0] as HTMLElement);
    await user.selectOptions(target(), 'Freezer');
    await said('Moves the whole entry');
    await book(user);
    await said('Nobody knows whether this was booked.');
    await user.click(entryRadios()[1] as HTMLElement);
    await said('What you have entered now would be booked in addition.');
    await pageBecomes(() => expect(effect()).not.toEqual([]));
    await book(user);
    await confirmation(/^Moved: /);
    const [first, second] = bookingsTo(server, TRANSFERS);
    expect(second?.headers.get('Idempotency-Key')).not.toBe(first?.headers.get('Idempotency-Key'));
    const entryOf = async (of: typeof first) => ((await sent(of)) as { lines: { stockEntryId: number }[] }).lines[0]?.stockEntryId;
    expect(await entryOf(second)).not.toBe(await entryOf(first));
    expect(state.transactions).toHaveLength(2);
  });

  it('D72: that a preview found the entry changed is not said while a booking has no answer: that may be what changed it', async () => {
    const { user, state } = await lostPart();
    Object.assign(flour(state), { dueDate: '2027-02-03', version: 9 }); // nobody has told the page
    await user.selectOptions(target(), 'Freezer');
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/02\/03\/2027/));
    await said('Due date: 02/03/2027 before');
    expect(screen.queryByText(MOVED)).toBeNull();
  });

  it('D72: that the entry has changed goes with a press, also one that is refused', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    Object.assign(flour(state), { dueDate: '2027-02-03', version: 4 });
    await user.selectOptions(target(), 'Fridge');
    await onPage(() => screen.queryByText(MOVED));
    await pageBecomes(() => expect(effect()).not.toEqual([]));
    const answer = server.handlerFor('POST', TRANSFERS);
    server.on('POST', TRANSFERS, (request) => (isBooking(request) ? problem(422, 'CONVERSION_NOT_FOUND') : answer(request)));
    await book(user);
    await pageBecomes(() => expect(bookingsTo(server, TRANSFERS)).toHaveLength(1));
    await pageBecomes(() => expect(screen.queryByText(MOVED)).toBeNull());
  });

  it('FM-BK-6, D54, D72: a lost answer, then an input that differs: a booking of its own with the present version', async () => {
    const { user, server, state } = await lostPart();
    await user.type(amount(), '{Backspace}{Backspace}{Backspace}300');
    await said('Moves 300 g');
    await book(user);
    await confirmation('Moved: 300 g Flour');
    const [first, second] = bookingsTo(server, TRANSFERS);
    expect(second?.headers.get('Idempotency-Key')).not.toBe(first?.headers.get('Idempotency-Key'));
    expect(await booked(server)).toMatchObject({ lines: [{ version: 4, amount: 300 }] });
    expect(state.transactions).toHaveLength(2);
  });

  it('FM-BK-6, D59: a booking that never arrived, and the entry changed by others: the repetition is refused, which is said with the entry as it is; the next press books that', async () => {
    let isLost = true;
    const { user, server, state } = await renderBooking(PAGE, { arrange: (household, fake) => {
      oneFlour()(household);
      const answer = fake.handlerFor('POST', TRANSFERS);
      fake.on('POST', TRANSFERS, (request) => (isLost && isBooking(request) ? Promise.reject(new TypeError('no connection')) : answer(request)));
    } });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    await book(user);
    await said('Nobody knows whether this was booked.');
    isLost = false;
    Object.assign(flour(state), { dueDate: '2027-02-03', version: 4 });
    stockChanged();
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/02\/03\/2027/));
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'x');
    await pageBecomes(() => expect(due()).toHaveValue('2027-02-03')); // the form follows the entry
    await user.clear(screen.getByRole('textbox', { name: 'Note' }));
    await user.clear(due()); // as it was sent
    await book(user);
    await said(`${CHANGED}. It is shown as it is now`);
    expect(state.transactions).toHaveLength(0);
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(await booked(server)).toMatchObject({ lines: [{ version: 4 }] });
  });

  it('D72: a preview about an entry that has changed reads it again: the form shows it before the button is pressed', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    Object.assign(flour(state), { dueDate: '2027-02-03', version: 4 });
    await user.selectOptions(target(), 'Fridge');
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/02\/03\/2027/));
    await pageBecomes(() => expect(due()).toHaveValue('2027-02-03'));
    const moved = await onPage(() => screen.queryByText(MOVED));
    expect(moved.closest('[role="status"]')).not.toBeNull(); // politely, and once
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'x');
    expect(screen.getAllByText(MOVED)).toHaveLength(1);
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(1);
    expect(screen.queryByText(MOVED)).toBeNull();
  });

  it('D72: that the entry has changed is said of the entry chosen, not of another one chosen since', async () => {
    const { user, state } = await renderBooking(PAGE);
    await chooseProduct(user, 'Flour');
    await user.click(entryRadios()[0] as HTMLElement);
    Object.assign(flour(state), { dueDate: '2027-02-03', version: 4 });
    await user.selectOptions(target(), 'Freezer');
    await onPage(() => screen.queryByText(MOVED));
    await user.click(entryRadios()[1] as HTMLElement);
    await pageBecomes(() => expect(screen.queryByText(MOVED)).toBeNull());
  });

  it('W03.7: the stock page behind the dialog is told of it: it is read again once', async () => {
    const { user, server, booking: state } = await renderEntries();
    await openFromButton(user, `Move: ${FLOUR}`, 'Move');
    await onPage(() => within(target()).queryByRole('option', { name: 'Fridge' }));
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    const changed = entriesOf(state).find(({ id }) => id === 103) as StockEntryResponse;
    Object.assign(changed, { dueDate: '2027-02-03', version: changed.version + 1 });
    await book(user);
    await said(CHANGED);
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
    expect(state.transactions).toHaveLength(0);
  });

  it('D59, D66: changed, but the entries cannot be read: it is not claimed to be shown, and nothing is booked until it is', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    Object.assign(flour(state), { dueDate: '2027-02-03', version: flour(state).version + 1 });
    const answer = server.handlerFor('GET', ENTRIES);
    server.on('GET', ENTRIES, () => problem(503, 'UNAVAILABLE'));
    await book(user);
    await said('how it is now could not be loaded');
    expect(document.body).not.toHaveTextContent('It is shown as it is now');
    await said('The stock entries could not be loaded');
    await pageBecomes(() => expect(due()).toHaveValue('2027-02-03')); // the preview knows it already
    await book(user);
    await said('whether the stock entry is still as shown could not be checked');
    server.on('GET', ENTRIES, answer);
    await book(user);
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/02\/03\/2027/));
    await pageBecomes(() => expect(due()).toHaveValue('2027-02-03'));
    await said('what would be booked has only now been determined');
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(1); // the one refused at first
    await book(user);
    await confirmation('Moved: 1,250 g Flour');
    expect(await sent(bookingsTo(server, TRANSFERS)[1])).toMatchObject({ lines: [{ version: 4, dueDate: '2027-02-03' }] });
  });

  it('D59: an entry that no longer exists: said, nothing booked, and the choice is read again', async () => {
    const { user, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    state.stock.products[1]?.entries.splice(0);
    await book(user);
    await said('this stock entry is no longer in stock');
    await said('Nothing of this product is in stock.');
    expect(state.transactions).toHaveLength(0);
  });

  it('W03.7, D59: an entry that no longer exists is refused with a 400: the stock page behind the dialog is told of it, too', async () => {
    const { user, server, booking: state } = await renderEntries();
    await openFromButton(user, `Move: ${FLOUR}`, 'Move');
    await onPage(() => within(target()).queryByRole('option', { name: 'Fridge' }));
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    const entries = state.stock.products[1]?.entries ?? [];
    entries.splice(entries.findIndex(({ entry }) => entry.id === 103), 1);
    await book(user);
    await said('this stock entry is no longer in stock');
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
  });

  it('D59: what was said of the entry as it was is outdated as soon as the choice shows another state', async () => {
    let previews: HeldRequests | undefined;
    const { user, state } = await renderBooking(PAGE, { arrange: (household, fake) => {
      oneFlour()(household);
      previews = holdBookings(fake, TRANSFERS, 'preview');
    } });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry: 1,250 g');
    previews?.arm();
    Object.assign(flour(state), { stockAmount: { ...flour(state).stockAmount, amount: 900 }, version: flour(state).version + 1 });
    stockChanged();
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/900\sg/));
    expect(effect()).toEqual([]);
  });
});

describe('what the preview depends on (FM-BK-12, FM-CH-3, D66)', () => {
  it('FM-BK-12, D66: a confirmation that was not on the page at the press is asked for first', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour({ freezable: false, dueDaysAfterFreezing: undefined }) });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Fridge');
    await said('Moves the whole entry');
    await user.selectOptions(target(), 'Freezer');
    await book(user);
    await said('Please check them and book again. Changed: Freeze it anyway');
    expect(freezeAnyway()).not.toBeChecked();
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(0);
  });

  it('FM-CH-3: a refrigerator chills as a freezer does', async () => {
    const { user } = await renderEntries();
    await openFromButton(user, 'Move: Cheese, 200 g, Pantry, due 02/01/2027, chill from 12/26/2026', 'Move');
    await onPage(() => within(target()).queryByRole('option', { name: 'Fridge' }));
    await user.selectOptions(target(), 'Fridge');
    await said('It is chilled there');
  });

  it('FM-BK-12: the time of the booking counts for the proposed date', async () => {
    const { user } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.selectOptions(target(), 'Freezer');
    await pageBecomes(() => expect(due()).toHaveValue('2027-03-26'));
    await user.type(screen.getByLabelText('Time'), '2026-12-20T18:30');
    await pageBecomes(() => expect(due()).toHaveValue('2027-03-20'));
  });
});

describe('from the stock page (W03.3, W19.1)', () => {
  it('Q-UX-1, W20.1: filled in and booked with the keyboard alone', async () => {
    const { user, server } = await renderEntries();
    const dialog = await openFromButton(user, `Move: ${FLOUR}`, 'Move');
    await pageBecomes(() => expect(within(dialog).getByRole('radio', { checked: true })).toHaveFocus());
    await onPage(() => within(target()).queryByRole('option', { name: 'Fridge' }));
    keys.likePerson();
    await tabTo(user, whole);
    await user.keyboard(' ');
    await tabTo(user, amount);
    await user.keyboard('250');
    await chooseWithKeys(user, target, 'Fridge');
    await said('Moves 250 g');
    await tabTo(user, () => within(dialog).getByRole('button', { name: 'Move' }));
    await user.keyboard('{Enter}');
    await removed(dialog);
    await confirmation('Moved: 250 g Flour');
    expect(await booked(server)).toMatchObject({ lines: [{ stockEntryId: 103, amount: 250, unit: '1', locationId: 1 }] });
  });

  it('W03.3: with its entry; the list is read again once; "undo" puts it back', async () => {
    const { user, server } = await renderEntries();
    const dialog = await openFromButton(user, `Move: ${FLOUR}`, 'Move');
    await pageBecomes(() => expect(within(dialog).getByRole('radio', { checked: true })).toHaveFocus());
    await onPage(() => within(target()).queryByRole('option', { name: 'Fridge' }));
    await user.selectOptions(target(), 'Fridge');
    await said('Moves it from Pantry to Fridge');
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await book(user);
    await removed(dialog);
    const notice = await confirmation('Moved: 1,250 g Flour');
    await onPage(() => screen.queryByRole('button', { name: /^Move: Flour, 1,250.g, Fridge/ }));
    expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1);
    expect(document.body).not.toHaveFocus();
    await user.click(within(notice).getByRole('button', { name: /Undo/ }));
    await onPage(() => screen.queryByRole('button', { name: /^Move: Flour, 1,250.g, Pantry/ }));
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1);
  });

  it('W00.7, Q-UX-1: with the keyboard alone; Enter in a field books nothing; Escape asks before input is given up', async () => {
    const { user, server } = await renderEntries();
    const dialog = await openFromButton(user, `Move: ${FLOUR}`, 'Move');
    await pageBecomes(() => expect(within(dialog).getByRole('radio', { checked: true })).toHaveFocus());
    keys.likePerson();
    await user.tab();
    expect(whole()).toHaveFocus();
    await user.keyboard(' ');
    await user.tab();
    await user.keyboard('5{Enter}');
    expect(amount()).toHaveValue('5');
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(0);
    await user.keyboard('{Escape}');
    await discardInput(user);
    await removed(dialog);
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(0);
    await pageBecomes(() => expect(screen.getByRole('button', { name: /^Move: Flour, 1,250/ })).toHaveFocus());
  });

  it('W04.4: a scan in the dialog changes no field and books nothing', async () => {
    const { user, server } = await renderEntries();
    await openFromButton(user, `Move: ${FLOUR}`, 'Move');
    await user.click(whole());
    amount().focus();
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await said('The scanned code 4001234567893 was not used');
    expect(amount()).toHaveValue('');
    expect(bookingsTo(server, TRANSFERS)).toHaveLength(0);
  });

  it('W03.3: without the permission to book nothing is offered', async () => {
    await renderStockForBooking({ permissions: READER });
    expect(screen.queryByRole('button', { name: /^(Move|Split|Actions for)/ })).toBeNull();
  });
});

describe('German (Q-I18N)', () => {
  it('Q-I18N, W20.1: amounts and dates of the language', async () => {
    const { user } = await renderBooking(PAGE, { german: true, arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.click(screen.getByRole('checkbox', { name: 'Den ganzen Satz umlagern' }));
    await user.type(screen.getByRole('textbox', { name: 'Menge' }), '0,5');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Neuer Lagerort' }), 'Freezer');
    await said('Lagert 0,5 g als eigenen Satz um; 1.249,5 g bleiben hier: Pantry');
    await said('Fälligkeit: vorher keine, danach 26.03.2027');
    await pressButton(user, 'Umlagern');
    await confirmation('Umgelagert: 0,5 g Flour');
  });
});
