import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { stockChanged } from '@/shared/booking';
import {
  chooseProduct, confirmation, entryRadios, entryTexts, findProduct, openedDialog, renderBooking, renderStockForBooking,
} from '@/test/booking/bookingPages';
import { bookingsTo, loseAnswers, reversalOf, type BookingState } from '@/test/booking/bookingServer';
import { holdBookings, type HeldRequests } from '@/test/booking/heldBookings';
import { OPENINGS } from '@/test/booking/stockInServer';
import { onPage, pageBecomes, removed } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { plain, sent, type User } from '@/test/pageActions';
import { named } from '@/test/stock/stockPages';

const PAGE = '/bookings/opening';
const press = (user: User, name: string) => user.click(screen.getByRole('button', { name: named(name) }));
const said = (text: string) => onPage(() => screen.queryByText((_, element) => element !== null
  && element.children.length === 0 && plain(element.textContent).includes(text)));
const whole = () => screen.getByRole('checkbox', { name: 'Open the whole entry' });
const move = () => screen.getByRole('checkbox', { name: /^Move to/ });
const amount = () => screen.getByRole('textbox', { name: 'Amount' });
const location = () => screen.getByRole('combobox', { name: 'Location' });
const due = () => screen.getByLabelText('Due date');
const freezeAnyway = () => screen.queryByRole('checkbox', { name: 'Freeze it anyway' });
const open = (user: User) => press(user, 'Open');
const booked = async (server: FakeServer) => sent(bookingsTo(server, OPENINGS).at(-1));
const effect = () => within(screen.getByRole('list', { name: 'What opening changes' })).getAllByRole('listitem').map(({ textContent }) => plain(textContent));
/** Flour in the pantry (1,250 g) is moved to the fridge when opened and lasts for ten days then. */
const movedFlour = (more: Partial<BookingState['details'][number]> = {}) => (state: BookingState): void => {
  state.details[2] = { ...state.details[2], moveOnOpen: true, consumeLocation: { id: 1, name: 'Fridge' }, dueDaysAfterOpen: 10, ...more };
  for (const { entry } of state.stock.products[1]?.entries ?? []) {
    entry.opened = entry.id === 104;
  }
};

const allOf = (product: number, isOpened: boolean) => (state: BookingState): void => {
  for (const { entry } of state.stock.products[product]?.entries ?? []) {
    entry.opened = isOpened;
  }
};

/** It goes on: Vue takes an event for older than a handler added within the same millisecond. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('opening (W19.4, FM-BK-10)', () => {
  it('W19.4, W00.2: only unopened entries; the only one is chosen; opened whole and moved as the server proposes', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: movedFlour() });
    expect(screen.getByRole('heading', { level: 1, name: 'Open' })).toBeInTheDocument();
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(entryRadios()[0]).toBeChecked());
    expect(entryTexts()).toHaveLength(1);
    expect(entryRadios()[0]).toHaveFocus();
    await pageBecomes(() => expect(move()).toBeChecked());
    expect(move()).toHaveAccessibleName('Move to the place of consumption (Fridge)');
    expect(location()).toHaveDisplayValue('Fridge');
    expect(location()).toHaveAccessibleDescription('Proposed');
    expect(due()).toHaveValue('2027-01-05');
    expect(due()).toHaveAccessibleDescription('Proposed');
    expect(effect()).toEqual(['Opens the whole entry: 1,250 g', 'Moves it from Pantry to Fridge', 'Due date: none before, 01/05/2027 afterwards']);
    await open(user);
    await confirmation('Opened: 1,250 g Flour');
    expect(await booked(server)).toEqual({ stockEntryId: 103, locationId: 1, dueDate: '2027-01-05', useDefaults: false });
    expect(state.stock.products[1]?.entries.find(({ entry }) => entry.id === 103)?.entry)
      .toMatchObject({ opened: true, openedOn: '2026-12-26', location: { id: 1 } });
    expect(screen.getByRole('searchbox')).toHaveFocus();
  });

  it('FM-BK-10: a part becomes an entry of its own and stays where it is when the user says so', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: movedFlour() });
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(move()).toBeChecked());
    await user.click(whole());
    await user.type(amount(), '250');
    await user.click(move());
    await said('Opens 250 g, which becomes an entry of its own; 1,000 g stays unopened');
    expect(screen.queryByRole('combobox', { name: 'Location' })).toBeNull();
    await user.type(screen.getByRole('textbox', { name: 'Note' }), ' for bread ');
    await open(user);
    await confirmation('Opened: 250 g Flour');
    expect(await booked(server)).toEqual({ stockEntryId: 103, amount: 250, unit: '1', move: false, dueDate: '2027-01-05', note: 'for bread', useDefaults: false });
    expect(state.stock.products[1]?.entries.map(({ entry }) => [entry.stockAmount.amount, entry.opened, entry.location.name]))
      .toEqual([[250, true, 'Fridge'], [1000, false, 'Pantry'], [250, true, 'Pantry']]);
  });

  it('W19.4: to any other location; what the user chose is not replaced when the amount changes', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: movedFlour() });
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Fridge'));
    await user.selectOptions(location(), 'Freezer');
    await said('It is frozen by this');
    expect(move()).toHaveAccessibleName('Move to another location');
    await user.click(whole());
    await user.type(amount(), '100');
    await said('Opens 100 g');
    expect(location()).toHaveDisplayValue('Freezer');
    await open(user);
    await confirmation('Opened: 100 g Flour');
    expect(await booked(server)).toMatchObject({ amount: 100, locationId: 2 });
  });

  it('W19.4: a product without a place of consumption: nothing is moved until a location is chosen', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      movedFlour({ moveOnOpen: false })(state);
      state.lacking = { 2: ['consumeLocation'] };
    } });
    await chooseProduct(user, 'Flour');
    await said('Opens the whole entry');
    expect(move()).toHaveAccessibleName('Move to another location');
    expect(move()).not.toBeChecked();
    await user.click(move());
    expect(location()).toHaveValue('');
    await open(user);
    await pageBecomes(() => expect(location()).toBeInvalid());
    expect(location()).toHaveFocus();
    expect(bookingsTo(server, OPENINGS)).toHaveLength(0);
    await user.selectOptions(location(), 'Fridge');
    await said('Moves it from Pantry to Fridge');
    await open(user);
    await confirmation('Opened: 1,250 g Flour');
    expect(await booked(server)).toMatchObject({ locationId: 1 });
  });

  it('W19.4: moving can be chosen for a product that is not moved by itself; the place of consumption is proposed', async () => {
    const { user } = await renderBooking(PAGE, { arrange: movedFlour({ moveOnOpen: false }) });
    await chooseProduct(user, 'Flour');
    await said('Opens the whole entry');
    expect(move()).not.toBeChecked();
    await user.click(move());
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Fridge'));
    expect(move()).toHaveFocus();
  });

  it('FM-BK-10: a due date the user entered is booked; an emptied one leaves that of the entry', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-20')); // already earlier than three days after opening
    await user.clear(due());
    expect(due()).toHaveAccessibleDescription('Empty: the entry keeps its due date');
    await user.click(whole());
    await user.type(amount(), '100');
    await user.type(due(), '2026-12-22');
    await said('Due date: 12/20/2026 before, 12/22/2026 afterwards');
    expect(effect()).toContain('Chill from: none before, 12/20/2026 afterwards');
    await user.clear(due());
    await open(user);
    await confirmation('Opened: 100 ml Milk');
    expect(await booked(server)).toEqual({ stockEntryId: 101, amount: 100, unit: '3', move: false, useDefaults: false });
  });

  it('D57: with an emptied due date the effect is that of what will be booked: the entry keeps its date, and still goes where proposed', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      movedFlour()(state);
      Object.assign(state.stock.products[1]?.entries.find(({ entry }) => entry.id === 103)?.entry ?? {}, { dueDate: '2027-06-01' });
    } });
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(due()).toHaveValue('2027-01-05'));
    expect(effect()).toContain('Due date: 06/01/2027 before, 01/05/2027 afterwards');
    await user.clear(due());
    await pageBecomes(() => expect(effect()).toEqual(['Opens the whole entry: 1,250 g', 'Moves it from Pantry to Fridge']));
    await user.selectOptions(location(), 'Freezer');
    await pageBecomes(() => expect(effect()).toEqual(['Opens the whole entry: 1,250 g', 'Moves it from Pantry to Freezer', 'It is frozen by this']));
    await open(user);
    await confirmation('Opened: 1,250 g Flour');
    expect(await booked(server)).toEqual({ stockEntryId: 103, locationId: 2, useDefaults: false });
  });

  it('W19.4: the server is asked with the time that will be booked', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: movedFlour() });
    await chooseProduct(user, 'Flour');
    await user.type(screen.getByLabelText('Time'), '2026-12-25T18:30');
    await pageBecomes(() => expect(due()).toHaveValue('2027-01-04'));
    expect(await sent(server.requestsTo('POST', OPENINGS).at(-1))).toMatchObject({ occurredAt: '2026-12-25T17:30:00.000Z' });
    await open(user);
    await confirmation('Opened: 1,250 g Flour');
    expect(await booked(server)).toMatchObject({ dueDate: '2027-01-04', occurredAt: '2026-12-25T17:30:00.000Z' });
  });

  it('Q-UX-1: the effect is a list with a name, and is announced when it changes', async () => {
    const { user } = await renderBooking(PAGE, { arrange: movedFlour() });
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(effect()).toHaveLength(3));
    await pageBecomes(() => expect(screen.getAllByRole('status').map(({ textContent }) => plain(textContent)).join())
      .toContain('Opens the whole entry: 1,250 g. Moves it from Pantry to Fridge'));
  });

  it('D35: a product that never expires has no due date here', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: movedFlour({ neverExpires: true }) });
    await chooseProduct(user, 'Flour');
    await said('Opens the whole entry');
    await pageBecomes(() => expect(screen.queryByLabelText('Due date')).toBeNull());
    await open(user);
    await confirmation('Opened: 1,250 g Flour');
    expect(await booked(server)).not.toHaveProperty('dueDate');
  });

  it('FM-BK-12, D57: what leaves a freezer is thawed by it; into one needs the confirmation, which another location takes back', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: movedFlour({ freezable: false, consumeLocation: { id: 2, name: 'Freezer' } }) });
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(freezeAnyway()).toBeInTheDocument());
    await open(user);
    expect(freezeAnyway()).toBeInvalid();
    expect(freezeAnyway()).toHaveFocus();
    await user.click(freezeAnyway() as HTMLElement);
    await user.selectOptions(location(), 'Pantry');
    expect(freezeAnyway()).toBeNull();
    await user.selectOptions(location(), 'Freezer');
    await pageBecomes(() => expect(freezeAnyway()).not.toBeChecked());
    await user.click(freezeAnyway() as HTMLElement);
    await open(user);
    await confirmation('Opened: 1,250 g Flour');
    expect(await booked(server)).toMatchObject({ locationId: 2, confirmNotFreezable: true });

    await findProduct(user, 'Stew');
    await pageBecomes(() => expect(entryRadios()[0]).toBeChecked());
    await user.click(move());
    await user.selectOptions(location(), 'Fridge');
    await said('It is thawed by this');
  });

  it('W19.4: with several unopened entries one must be chosen', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: allOf(0, false) });
    await chooseProduct(user, 'Milk');
    expect(entryRadios()).toHaveLength(2);
    expect(due()).not.toHaveAccessibleDescription(); // there is no entry yet that could keep its date
    await open(user);
    expect(screen.getByRole('radiogroup', { name: 'Stock entry' })).toHaveAttribute('aria-invalid', 'true');
    expect(entryRadios()[0]).toHaveFocus();
    expect(bookingsTo(server, OPENINGS)).toHaveLength(0);
  });

  it('W19.4: a product whose entries are all opened says so, and nothing can be booked', async () => {
    const { user } = await renderBooking(PAGE, { arrange: allOf(1, true) });
    await findProduct(user, 'Flour');
    await said('There is no unopened entry of this product in stock.');
    expect(screen.queryByRole('button', { name: 'Open' })).toBeNull();
  });
});

describe('refusals and repetition (FM-BK-6, FM-BK-10, D57)', () => {
  it('FM-BK-10: more than the entry holds: said before booking, the available amount can be taken', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-20'));
    await user.click(whole());
    await user.type(amount(), '2000');
    await said('There is not that much left in this stock entry.');
    await open(user);
    await pageBecomes(() => expect(amount()).toBeInvalid());
    await press(user, 'Use the available amount (1,000 ml)');
    expect(amount()).toHaveValue('1000');
    expect(amount()).toHaveFocus();
    await open(user);
    await confirmation('Opened: 1,000 ml Milk');
    expect(await booked(server)).toMatchObject({ amount: 1000, unit: '3' });
  });

  it.each([
    ['opened', 'This stock entry has already been opened.', allOf(1, true)],
    ['used up', 'This stock entry', (state: BookingState) => {
      const [of] = state.stock.products.slice(1, 2);
      of?.entries.splice(0).forEach((entry) => state.closed.set(entry.entry.id, { of, entry }));
    }],
  ])('FM-BK-10: an entry that somebody else has %s meanwhile is refused, and the choice read again', async (_name, text, change) => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: movedFlour() });
    await chooseProduct(user, 'Flour');
    await said('Opens the whole entry');
    change(state);
    await open(user);
    await said(text);
    await pageBecomes(() => expect(screen.queryByRole('radiogroup', { name: 'Stock entry' })).toBeNull());
    expect(document.body).not.toHaveFocus();
    expect(state.transactions).toHaveLength(0);
    expect(bookingsTo(server, OPENINGS)).toHaveLength(1);
  });

  it('FM-BK-6: a lost answer, then the same again: opened once, with the same key, although the entry is opened by now', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: movedFlour() });
    loseAnswers(server, OPENINGS);
    await chooseProduct(user, 'Flour');
    await said('Opens the whole entry');
    await open(user);
    await said('Nobody knows whether this was booked.');
    await open(user);
    await confirmation('Opened: 1,250 g Flour');
    const [first, second] = bookingsTo(server, OPENINGS);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-10: a chosen entry somebody else has opened is no longer accepted once the entries were read again', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: allOf(0, false) });
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[0] as HTMLElement);
    await said('Opens the whole entry');
    Object.assign(state.stock.products[0]?.entries.find(({ entry }) => entry.id === 101)?.entry ?? {}, { opened: true });
    stockChanged();
    await pageBecomes(() => expect(entryRadios()).toHaveLength(1));
    await open(user);
    await said('This stock entry has already been opened. Please choose another one.');
    expect(bookingsTo(server, OPENINGS)).toHaveLength(0);
  });

  it('FM-BK-6: a proposal that changes between the press and the lost answer changes nothing: opened once, with the same key and body', async () => {
    let requests: HeldRequests | undefined;
    const { user, server, state } = await renderBooking(PAGE, { arrange: (booking, fake) => {
      movedFlour()(booking);
      loseAnswers(fake, OPENINGS);
      requests = holdBookings(fake, OPENINGS, 'booking');
    } });
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(due()).toHaveValue('2027-01-05'));
    requests?.arm();
    await open(user);
    await pageBecomes(() => expect(requests?.waiting).toHaveLength(1));
    const asked = server.requestsTo('POST', OPENINGS).length;
    movedFlour({ dueDaysAfterOpen: 5, moveOnOpen: false })(state);
    stockChanged();
    await pageBecomes(() => expect(server.requestsTo('POST', OPENINGS).length).toBeGreaterThan(asked));
    requests?.waiting[0]?.();
    await said('Nobody knows whether this was booked.');
    expect(due()).toHaveValue('2027-01-05');
    expect(move()).toBeChecked();
    await open(user);
    await pageBecomes(() => expect(requests?.waiting).toHaveLength(2));
    requests?.waiting[1]?.();
    await confirmation('Opened: 1,250 g Flour');
    const [first, second] = bookingsTo(server, OPENINGS);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });

  it('D57: pressed right after a change: the due date nobody has seen is shown and named first', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: movedFlour({ dueDaysAfterFreezing: 90, dueDaysAfterOpen: undefined }) });
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Fridge'));
    await user.selectOptions(location(), 'Freezer');
    await open(user);
    await said('Please check them and book again. Changed: Due date.');
    expect(bookingsTo(server, OPENINGS)).toHaveLength(0);
    await pageBecomes(() => expect(due()).toHaveValue('2027-03-26'));
    await open(user);
    await confirmation('Opened: 1,250 g Flour');
    expect(await booked(server)).toMatchObject({ dueDate: '2027-03-26', locationId: 2 });
  });

  it.each([[false, 'the proposals have been adapted to your input'], [true, 'whether the proposals fit your input could not be checked']])(
    'FM-BK-6, D54: after a lost answer (the server away afterwards: %s) a press that stops speaks of itself only, the warning stays', async (isAway, reason) => {
      let isDown = false;
      const { user, state } = await renderBooking(PAGE, { arrange: (booking, fake) => {
        movedFlour({ dueDaysAfterFreezing: 90, dueDaysAfterOpen: undefined })(booking);
        loseAnswers(fake, OPENINGS);
        const answer = fake.handlerFor('POST', OPENINGS);
        fake.on('POST', OPENINGS, (request) => (isDown ? Promise.reject(new TypeError('no connection')) : answer(request)));
      } });
      await chooseProduct(user, 'Flour');
      await pageBecomes(() => expect(location()).toHaveDisplayValue('Fridge'));
      await user.click(whole());
      await user.type(amount(), '500');
      await said('500 g');
      await open(user);
      await said('Nobody knows whether this was booked.');
      expect(state.transactions).toHaveLength(1);
      isDown = isAway;
      await user.selectOptions(location(), 'Freezer');
      await open(user);
      await said(`This time nothing was booked: ${reason}`);
      await said('The server did not answer to an earlier booking of this form: nobody knows whether it was booked.');
      expect(state.transactions).toHaveLength(1);
    });

  it('FM-BK-12, D62: a confirmation nobody has been asked for yet stops the press and is named; that goes at the next press', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: movedFlour({ freezable: false }) });
    await chooseProduct(user, 'Flour');
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Fridge'));
    await user.clear(due()); // so that only the confirmation is new
    await user.selectOptions(location(), 'Freezer');
    await open(user);
    await said('Changed: Freeze it anyway.');
    await open(user);
    await said('Please correct the marked fields');
    expect(screen.queryByText(/This time nothing was booked/)).toBeNull();
    expect(bookingsTo(server, OPENINGS)).toHaveLength(0);
  });

  it('D57: a preview the server cannot give is said; a second press books what is shown', async () => {
    let isDown = true;
    const { user, server } = await renderBooking(PAGE, { arrange: (state, fake) => {
      movedFlour()(state);
      const answer = fake.handlerFor('POST', OPENINGS);
      fake.on('POST', OPENINGS, (request) => (isDown ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await chooseProduct(user, 'Flour');
    await onPage(() => screen.queryByRole('button', { name: /Try again/ }));
    await open(user);
    await said('whether the proposals fit your input could not be checked');
    expect(bookingsTo(server, OPENINGS)).toHaveLength(0);
    expect(screen.getByRole('button', { name: 'Open' })).toHaveFocus();
    isDown = false;
    await open(user); // what the form shows, not what the server would propose by now
    await confirmation('Opened: 1,250 g Flour');
    expect(await booked(server)).toEqual({ stockEntryId: 103, move: false, useDefaults: false });
  });
});

describe('from the stock page (W19.1, W03.3)', () => {
  it('W03.3, W19.1: offered at unopened entries only; the list shows both entries afterwards, and "undo" joins them again', async () => {
    const { user, server, booking } = await renderStockForBooking({ arrange: movedFlour() });
    await user.click(screen.getByRole('radio', { name: 'Single entries' }));
    const opener = await onPage(() => screen.queryByRole('button', { name: named('Open: Flour, 1,250 g, Pantry, purchased 12/01/2026') }));
    expect(screen.getAllByRole('button', { name: /^Open: / })).toHaveLength(5); // 7 entries, 2 of them opened
    await user.click(opener);
    const dialog = await openedDialog('Open');
    expect(within(dialog).getByText('Flour', { selector: 'strong' })).toBeInTheDocument();
    await pageBecomes(() => expect(entryRadios()[0]).toHaveFocus());
    await user.click(whole());
    await user.type(amount(), '250');
    await said('Opens 250 g');
    await user.click(within(dialog).getByRole('button', { name: 'Open' }));
    await removed(dialog);
    const notice = await confirmation('Opened: 250 g Flour');
    await onPage(() => screen.queryByRole('button', { name: named('Open: Flour, 1,000 g, Pantry, purchased 12/01/2026') }));
    expect(screen.queryByRole('button', { name: /^Open: Flour, 250 g/ })).toBeNull();
    expect(await booked(server)).toMatchObject({ stockEntryId: 103, amount: 250, locationId: 1 });
    await user.click(within(notice).getByRole('button', { name: /Undo/ }));
    await onPage(() => screen.queryByRole('button', { name: named('Open: Flour, 1,250 g, Pantry, purchased 12/01/2026') }));
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1);
    expect(booking.stock.products[1]?.entries).toHaveLength(2);
  });
});

describe('giving up (W00.7)', () => {
  const discard = async (user: User) => user.click(within(await onPage(() => screen.queryByRole('alertdialog'))).getByRole('button', { name: /Discard/ }));

  it('W00.7: "cancel" on the page asks when something was entered and starts anew', async () => {
    const { user } = await renderBooking(PAGE, { arrange: movedFlour() });
    await chooseProduct(user, 'Flour');
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'x');
    await press(user, 'Cancel');
    await discard(user);
    await onPage(() => screen.queryByRole('searchbox'));
    expect(screen.queryByRole('radiogroup', { name: 'Stock entry' })).toBeNull();
  });

  it('W00.7: the dialog asks before it gives up what was entered', async () => {
    const { user, server } = await renderStockForBooking({ arrange: movedFlour() });
    await user.click(screen.getByRole('radio', { name: 'Single entries' }));
    await user.click(await onPage(() => screen.queryByRole('button', { name: named('Open: Flour, 1,250 g, Pantry, purchased 12/01/2026') })));
    const dialog = await openedDialog('Open');
    await user.type(within(dialog).getByRole('textbox', { name: 'Note' }), 'x');
    await user.keyboard('{Escape}');
    await discard(user);
    await removed(dialog);
    expect(bookingsTo(server, OPENINGS)).toHaveLength(0);
  });
});

describe('German (Q-I18N)', () => {
  it('Q-I18N, W19.4: amounts and dates of the language', async () => {
    const { user } = await renderBooking(PAGE, { german: true, arrange: movedFlour() });
    await chooseProduct(user, 'Flour');
    await user.click(screen.getByRole('checkbox', { name: 'Den ganzen Satz öffnen' }));
    await user.type(screen.getByRole('textbox', { name: 'Menge' }), '0,5');
    await said('Öffnet 0,5 g als eigenen Satz; 1.249,5 g bleiben ungeöffnet');
    await said('Fälligkeit: vorher keine, danach 05.01.2027');
    await said('Lagert von Pantry nach Fridge um');
    await press(user, 'Öffnen');
    await confirmation('Geöffnet: 0,5 g Flour');
  });
});
