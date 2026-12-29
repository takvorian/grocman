import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { StockEntryResponse } from '@/api';
import {
  changeAndChangeBack, chooseProduct, chooseWithKeys, confirmation, discardInput, effectOf, entryRadios,
  expectRepetition, openFromButton, pressButton, renderBooking, renderEntries, said, tabTo,
} from '@/test/booking/bookingPages';
import { bookingsTo, ENTRIES, entriesOf, isBooking, loseAnswers, reversalOf, useUp, type BookingState } from '@/test/booking/bookingServer';
import { SPLITS } from '@/test/booking/entryServer';
import { holdBookings, type HeldRequests } from '@/test/booking/heldBookings';
import { onPage, pageBecomes, removed } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { stockedEntry, STOCK_PATH } from '@/test/stock/stockServer';

const keys = simulateKeys();
const PAGE = '/bookings/split';
const FLOUR = 'Flour, 1,250 g, Pantry, purchased 12/01/2026';
const part = (index: number) => within(screen.getByRole('group', { name: `Part ${index}` }));
const amount = (index: number) => part(index).getByRole('textbox', { name: 'Amount' });
const location = (index: number) => part(index).getByRole('combobox', { name: 'Location' });
const opened = (index: number) => part(index).getByRole('checkbox', { name: 'Opened' });
const type = (index: number) => part(index).getByRole('combobox', { name: 'Container type' });
const tare = (index: number) => part(index).getByRole('textbox', { name: 'Tare (g)' });
const due = (index: number) => part(index).getByLabelText('Due date');
const freezeAnyway = (index: number) => part(index).queryByRole('checkbox', { name: 'Freeze it anyway' });
const effect = (index: number) => effectOf(`What becomes of part ${index}`);
const rest = () => effectOf('What stays');
const book = (user: User) => user.click(within(screen.queryByRole('dialog') ?? document.body).getByRole('button', { name: 'Split' }));
const booked = async (server: FakeServer) => sent(bookingsTo(server, SPLITS).at(-1));
const entry = (state: BookingState, id: number) => entriesOf(state).find((one) => one.id === id) as StockEntryResponse;
/** Only the flour in the pantry (1,250 g, no due date); opened it lasts for 10 days, frozen for 90. */
const oneFlour = (more: Partial<BookingState['details'][number]> = {}, ofEntry: Partial<StockEntryResponse> = {}) => (state: BookingState): void => {
  state.details[2] = { ...state.details[2], dueDaysAfterOpen: 10, dueDaysAfterFreezing: 90, ...more };
  const flour = state.stock.products[1];
  flour?.entries.splice(0, flour.entries.length, ...flour.entries.filter((one) => one.entry.id === 103));
  Object.assign(entry(state, 103), ofEntry);
};
const inJar = { containerType: { id: 1, name: 'Clip jar 1 l' }, tareWeight: 340 };
const choicesRead = async () => {
  await onPage(() => within(location(1)).queryByRole('option', { name: 'Freezer' }));
  await onPage(() => within(type(1)).queryByRole('option', { name: 'Screw jar' }));
};

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('the split (W20.2, FM-BK-13)', () => {
  it('W20.2, W00.2: a part holds what the entry has; the rest is said, not entered; everything is booked as shown', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour({}, inJar) });
    expect(screen.getByRole('heading', { level: 1, name: 'Split' })).toBeInTheDocument();
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await pageBecomes(() => expect(location(1)).toHaveDisplayValue('Pantry'));
    expect(entryRadios()[0]).toHaveFocus();
    expect(type(1)).toHaveDisplayValue('Clip jar 1 l');
    expect(tare(1)).toHaveValue('340');
    expect(opened(1)).not.toBeChecked();
    expect(server.requestsTo('POST', SPLITS)).toHaveLength(0); // nothing to ask without an amount
    await user.type(amount(1), '250');
    await pageBecomes(() => expect(rest()).toEqual(['1,000 g stays in this entry: Pantry']));
    expect(effect(1)).toEqual(['250 g becomes an entry of its own']);
    await book(user);
    await confirmation('Split: 250 g Flour');
    expect(await booked(server)).toEqual({ stockEntryId: 103, version: 3,
      parts: [{ amount: 250, unit: '1', locationId: 3, opened: false, container: { containerTypeId: 1, tareWeight: 340 }, leaveEmpty: ['DUE_DATE'] }] });
    expect(state.stock.products[1]?.entries.map((one) => one.entry.stockAmount.amount)).toEqual([1000, 250]);
    expect(screen.getByRole('searchbox')).toHaveFocus();
  });

  it('FM-BK-13, D57: several parts with location, opened, container and tare of their own; opened and frozen parts get their dates', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour({}, { ...inJar, dueDate: '2027-06-01' }) });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await user.click(opened(1));
    await user.selectOptions(type(1), 'Screw jar');
    await pageBecomes(() => expect(due(1)).toHaveValue('2027-01-05'));
    expect(due(1)).toHaveAccessibleDescription('Proposed');
    expect(tare(1)).toHaveValue('240.5');
    await pressButton(user, 'Another part');
    expect(amount(2)).toHaveFocus();
    expect(type(2)).toHaveDisplayValue('Clip jar 1 l');
    await user.keyboard('500');
    await user.selectOptions(location(2), 'Freezer');
    await user.selectOptions(type(2), '');
    await user.clear(tare(2));
    await pageBecomes(() => expect(due(2)).toHaveValue('2027-03-26'));
    await pageBecomes(() => expect(effect(2)).toEqual(['500 g becomes an entry of its own', 'Moves it from Pantry to Freezer', 'It is frozen by this',
      'Due date: 06/01/2027 before, 03/26/2027 afterwards']));
    expect(rest()).toEqual(['500 g stays in this entry: Pantry']);
    await book(user);
    await confirmation(/^Split: /);
    expect(await booked(server)).toEqual({ stockEntryId: 103, version: 3, parts: [
      { amount: 250, unit: '1', locationId: 3, opened: true, container: { containerTypeId: 2, tareWeight: 240.5 }, dueDate: '2027-01-05' },
      { amount: 500, unit: '1', locationId: 2, opened: false, container: {}, dueDate: '2027-03-26' }] });
    expect(entry(state, 201)).toMatchObject({ opened: true, openedOn: '2026-12-26', containerType: { id: 2 } });
    expect(entry(state, 202)).not.toHaveProperty('containerType');
    expect(entry(state, 103)).toMatchObject({ stockAmount: { amount: 500 }, dueDate: '2027-06-01', tareWeight: 340 });
  });

  it('W20.2: a removed part is gone from the booking, the others keep what was entered; one part always stays', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    expect(screen.queryByRole('button', { name: 'Remove part 1' })).toBeNull();
    await user.type(amount(1), '100');
    await pressButton(user, 'Another part');
    await user.type(amount(2), '200');
    await user.selectOptions(location(2), 'Fridge');
    await pageBecomes(() => expect(rest()).toEqual(['950 g stays in this entry: Pantry']));
    await pressButton(user, 'Remove part 1');
    expect(amount(1)).toHaveValue('200');
    expect(amount(1)).toHaveFocus();
    expect(location(1)).toHaveDisplayValue('Fridge');
    await pageBecomes(() => expect(rest()).toEqual(['1,050 g stays in this entry: Pantry']));
    await book(user);
    await confirmation('Split: 200 g Flour');
    expect(await booked(server)).toMatchObject({ parts: [{ amount: 200, locationId: 1 }] });
  });

  it('D57, D62: an emptied due date is none, in the effect and in the booking, also where the entry has one', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour({}, { dueDate: '2027-06-01' }) });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await user.click(opened(1));
    await pageBecomes(() => expect(due(1)).toHaveValue('2027-01-05'));
    await user.clear(due(1));
    expect(due(1)).toHaveAccessibleDescription('Empty: the entry never expires');
    await pageBecomes(() => expect(effect(1)).toEqual(['250 g becomes an entry of its own', 'Due date: 06/01/2027 before, none afterwards']));
    await book(user);
    await confirmation('Split: 250 g Flour');
    expect((await booked(server) as { parts: object[] }).parts[0]).toMatchObject({ leaveEmpty: ['DUE_DATE'] });
    expect((await booked(server) as { parts: object[] }).parts[0]).not.toHaveProperty('dueDate');
    expect(entry(state, 201)).not.toHaveProperty('dueDate');
    expect(entry(state, 103)).toMatchObject({ dueDate: '2027-06-01' });
  });

  it('FM-CT-2: with a container type an empty tare is that of the type, which is said', async () => {
    const { user, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await user.selectOptions(type(1), 'Screw jar');
    await pageBecomes(() => expect(tare(1)).toHaveValue('240.5'));
    await user.clear(tare(1));
    expect(tare(1)).toHaveAccessibleDescription('Empty: the tare of the container type');
    await book(user);
    await confirmation('Split: 250 g Flour');
    expect(entry(state, 201)).toMatchObject({ tareWeight: 240.5 });
  });

  it('D35, FM-L-1: no due date for a product that never expires; a part may stay at an inactive location of the entry', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour({ neverExpires: true },
      { location: { id: 4, name: 'Café shelf' }, containerType: { id: 4, name: 'Box' }, tareWeight: 60 }) });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    expect(location(1)).toHaveDisplayValue('Café shelf (inactive)');
    expect(part(1).queryByLabelText('Due date')).toBeNull();
    await user.type(amount(1), '250');
    await book(user);
    await confirmation('Split: 250 g Flour');
    expect(await booked(server)).toMatchObject({ parts: [{ locationId: 4, container: { containerTypeId: 4 } }] });
  });
});

describe('what is refused (FM-BK-13, D57)', () => {
  it('FM-BK-13: parts that leave nothing are refused by the server, before booking and when booking', async () => {
    const { user, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '1250');
    await said('The parts add up to the whole amount.');
    await book(user);
    await said('The parts add up to the whole amount.');
    expect(state.transactions).toHaveLength(0);
    expect(document.body).not.toHaveFocus();
  });

  it('D57: more than is there is named at its part', async () => {
    const { user, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '1000');
    await pressButton(user, 'Another part');
    await user.type(amount(2), '500');
    await book(user);
    await pageBecomes(() => expect(amount(2)).toBeInvalid());
    expect(amount(2)).toHaveFocus();
    expect(amount(1)).not.toBeInvalid();
    expect(state.transactions).toHaveLength(0);
  });

  it('D57: what the server says of a container is shown at its field of the part', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (state, fake) => {
      oneFlour()(state);
      const answer = fake.handlerFor('POST', SPLITS);
      fake.on('POST', SPLITS, async (request) => answer(new Request(request,
        { body: (await request.clone().text()).replace('"containerTypeId":2', '"containerTypeId":4') })));
    } });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await user.selectOptions(type(1), 'Screw jar');
    await book(user);
    await pageBecomes(() => expect(type(1)).toBeInvalid());
    expect(type(1)).toHaveFocus();
  });

  it('W20.2: entry and amounts are required; nothing is sent', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await book(user);
    expect(screen.getByRole('radiogroup', { name: 'Stock entry' })).toHaveAttribute('aria-invalid', 'true');
    expect(amount(1)).toBeInvalid();
    expect(entryRadios()[0]).toHaveFocus();
    expect(server.requestsTo('POST', SPLITS)).toHaveLength(0);
  });

  it('FM-BK-12: a part not meant for freezing needs its own confirmation', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour({ freezable: false }) });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '100');
    await pressButton(user, 'Another part');
    await user.type(amount(2), '100');
    await user.selectOptions(location(2), 'Freezer');
    await pageBecomes(() => expect(freezeAnyway(2)).toBeInTheDocument());
    expect(freezeAnyway(1)).toBeNull();
    await book(user);
    expect(freezeAnyway(2)).toHaveFocus();
    await user.click(freezeAnyway(2) as HTMLElement);
    await book(user);
    await confirmation(/^Split: /);
    const { parts } = await booked(server) as { parts: object[] };
    expect(parts[1]).toMatchObject({ confirmNotFreezable: true });
    expect(parts[0]).not.toHaveProperty('confirmNotFreezable');
  });
});

describe('proposals and lost answers (FM-BK-6, D54, D66)', () => {
  it('D66: a due date nobody has seen when the button was pressed is shown and named with its part', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '100');
    await pressButton(user, 'Another part');
    await user.type(amount(2), '100');
    await pageBecomes(() => expect(rest()).toEqual(['1,050 g stays in this entry: Pantry']));
    await user.selectOptions(location(2), 'Freezer');
    await book(user);
    await said('Changed: part 2: Due date.');
    expect(bookingsTo(server, SPLITS)).toHaveLength(0);
    await pageBecomes(() => expect(due(2)).toHaveValue('2027-03-26'));
    await book(user);
    await confirmation(/^Split: /);
  });

  it('FM-BK-6, D54: a lost answer, then the same again: split once', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    loseAnswers(server, SPLITS);
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await pageBecomes(() => expect(rest()).not.toEqual([]));
    await book(user);
    await said('Nobody knows whether this was booked.');
    await book(user);
    await confirmation('Split: 250 g Flour');
    const [first, second] = bookingsTo(server, SPLITS);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-6, D54, D72: a lost answer, the input changed and changed back: the same request again; an input that differs is another with the present version', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    loseAnswers(server, SPLITS);
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await pageBecomes(() => expect(rest()).not.toEqual([]));
    await book(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/1,000\sg/));
    await changeAndChangeBack(user);
    loseAnswers(server, SPLITS); // once more
    await book(user);
    await said('Nobody knows whether this was booked.');
    await expectRepetition(server, SPLITS);
    expect(await booked(server)).toMatchObject({ version: 3 });
    expect(state.transactions).toHaveLength(1);
    await user.clear(amount(1));
    await user.type(amount(1), '300');
    await pageBecomes(() => expect(rest()).toEqual(['700 g stays in this entry: Pantry']));
    await book(user);
    await confirmation('Split: 300 g Flour');
    expect(await booked(server)).toMatchObject({ version: 4, parts: [{ amount: 300 }] });
    expect(new Set(bookingsTo(server, SPLITS).map(({ headers }) => headers.get('Idempotency-Key'))).size).toBe(2);
    expect(state.transactions).toHaveLength(2);
  });

  /** Two entries of Flour, 1,250 g with a due date and 700 g without; `down.is`: the preview fails. */
  async function renderTwo(down: { is: boolean }) {
    const app = await renderBooking(PAGE, { arrange: (state, fake) => {
      oneFlour({}, { dueDate: '2027-06-01' })(state);
      state.stock.products[1]?.entries.push(stockedEntry(109, { id: 2, name: 'Flour' }, 'Pantry', { amount: 700, unit: entry(state, 103).stockAmount.unit }));
      const answer = fake.handlerFor('POST', SPLITS);
      fake.on('POST', SPLITS, (request) => (!down.is || isBooking(request) ? answer(request) : problem(503, 'UNAVAILABLE')));
    } });
    await chooseProduct(app.user, 'Flour');
    await choicesRead();
    const choose = (text: RegExp) => app.user.click(entryRadios().find((radio) => text.test(radio.closest('label')?.textContent ?? '')) as HTMLElement);
    return { ...app, choose };
  }

  it('D62: an answer about another location says nothing about this one: the due date is not booked empty, and the field says so', async () => {
    const down = { is: false };
    const { user, server, choose } = await renderTwo(down);
    await choose(/700\sg/);
    await user.type(amount(1), '250');
    await pageBecomes(() => expect(rest()).not.toEqual([]));
    expect(due(1)).toHaveAccessibleDescription('Empty: the entry never expires');
    down.is = true;
    await user.selectOptions(location(1), 'Freezer');
    await pageBecomes(() => expect(due(1)).toHaveAccessibleDescription('Empty: the booking sets the day'));
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation('Split: 250 g Flour');
    expect(((await booked(server)) as { parts: object[] }).parts[0]).not.toHaveProperty('leaveEmpty');
  });

  it('D62: a due date the user has emptied stays so with another entry that has none, also when the preview fails', async () => {
    const down = { is: true };
    const { user, server, choose } = await renderTwo(down);
    await choose(/1,250\sg/);
    await pageBecomes(() => expect(due(1)).toHaveValue('2027-06-01'));
    await user.clear(due(1));
    await choose(/700\sg/);
    await user.type(amount(1), '100');
    await said('What would be booked could not be determined.');
    expect(due(1)).toHaveAccessibleDescription('Empty: the entry never expires');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation('Split: 100 g Flour');
    expect(await booked(server)).toMatchObject({ parts: [{ leaveEmpty: ['DUE_DATE'] }] });
  });

  it('D62, D66: a due date nobody knows about, for the preview failed: the booking sets it, which the field says; one the user empties is booked empty', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state, fake) => {
      oneFlour({}, { dueDate: '2027-06-01' })(state);
      state.stock.products[1]?.entries.push(stockedEntry(109, { id: 2, name: 'Flour' }, 'Pantry', { amount: 700, unit: entry(state, 103).stockAmount.unit }));
      const answer = fake.handlerFor('POST', SPLITS);
      fake.on('POST', SPLITS, (request) => (isBooking(request) ? answer(request) : problem(503, 'UNAVAILABLE')));
    } });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    expect(due(1)).not.toHaveAccessibleDescription(); // no entry is chosen: there is nothing to say about one
    await user.click(entryRadios().find((radio) => /700\sg/.test(radio.closest('label')?.textContent ?? '')) as HTMLElement);
    expect(due(1)).toHaveValue('');
    await pageBecomes(() => expect(due(1)).toHaveAccessibleDescription('Empty: the entry never expires')); // it is the content of the entry
    await user.type(amount(1), '250');
    await user.selectOptions(location(1), 'Freezer');
    await pageBecomes(() => expect(due(1)).toHaveAccessibleDescription('Empty: the booking sets the day'));
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation('Split: 250 g Flour');
    expect(((await booked(server)) as { parts: object[] }).parts[0]).not.toHaveProperty('leaveEmpty');

    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.click(entryRadios().find((radio) => /1,250\sg/.test(radio.closest('label')?.textContent ?? '')) as HTMLElement);
    await pageBecomes(() => expect(due(1)).toHaveValue('2027-06-01'));
    await user.clear(due(1));
    expect(due(1)).toHaveAccessibleDescription('Empty: the entry never expires');
    await user.type(amount(1), '100');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation('Split: 100 g Flour');
    expect(await booked(server)).toMatchObject({ parts: [{ leaveEmpty: ['DUE_DATE'] }] });
  });

  it('D66: a preview the server cannot give is said; the press says it once, the next one books what is shown', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state, fake) => {
      oneFlour({}, inJar)(state);
      const answer = fake.handlerFor('POST', SPLITS);
      fake.on('POST', SPLITS, (request) => (isBooking(request) ? answer(request) : problem(500, 'INTERNAL_ERROR')));
    } });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await user.selectOptions(type(1), 'Screw jar');
    expect(tare(1)).toHaveValue('240.5'); // FM-CT-2: never that of the container before
    await said('What would be booked could not be determined.');
    expect(rest()).toEqual([]);
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    expect(bookingsTo(server, SPLITS)).toHaveLength(0);
    await book(user);
    await confirmation('Split: 250 g Flour');
    expect(await booked(server)).toMatchObject({ parts: [{ container: { containerTypeId: 2, tareWeight: 240.5 } }] });
  });

  it('FM-CT-2: without a container there is no tare, with that of the entry it is that of the entry, also while the server cannot be asked', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (state, fake) => {
      oneFlour({}, inJar)(state);
      fake.on('POST', SPLITS, () => problem(500, 'INTERNAL_ERROR'));
    } });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.selectOptions(type(1), '');
    expect(tare(1)).toHaveValue('');
    await user.selectOptions(type(1), 'Clip jar 1 l');
    expect(tare(1)).toHaveValue('340');
    await user.clear(tare(1));
    await user.type(tare(1), '333');
    await user.selectOptions(type(1), 'Screw jar');
    expect(tare(1)).toHaveValue('333'); // the user's own
  });

  it('W19: the rest and the parts of an answer before are not shown while the server is asked', async () => {
    let previews: HeldRequests | undefined;
    const { user } = await renderBooking(PAGE, { arrange: (state, fake) => {
      oneFlour()(state);
      previews = holdBookings(fake, SPLITS, 'preview');
    } });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '25');
    await pageBecomes(() => expect(rest()).toEqual(['1,225 g stays in this entry: Pantry']));
    previews?.arm();
    await user.type(amount(1), '0');
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    expect([rest(), effect(1)]).toEqual([[], []]);
    previews?.waiting[0]?.();
    await pageBecomes(() => expect(rest()).toEqual(['1,000 g stays in this entry: Pantry']));
  });

  it('D62, D66: the preview is asked to leave the due date empty where the user has emptied the field, and goes on proposing the rest', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour({}, { dueDate: '2027-06-01' }) });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await user.click(opened(1));
    await pageBecomes(() => expect(due(1)).toHaveValue('2027-01-05'));
    await user.clear(due(1));
    await pageBecomes(() => expect(effect(1)).toEqual(['250 g becomes an entry of its own', 'Due date: 06/01/2027 before, none afterwards']));
    const asked = await sent(server.requestsTo('POST', SPLITS).at(-1));
    expect(asked).toMatchObject({ parts: [{ leaveEmpty: ['DUE_DATE'] }] });
    expect(asked).not.toHaveProperty('useDefaults');
  });

  it('FM-BK-12, D66: a confirmation that was not on the page at the press is asked for first', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: oneFlour({ freezable: false, dueDaysAfterFreezing: undefined }) });
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await pageBecomes(() => expect(rest()).not.toEqual([]));
    await user.selectOptions(location(1), 'Freezer');
    await book(user);
    await said('Changed: Freeze it anyway');
    expect(freezeAnyway(1)).not.toBeChecked();
    expect(bookingsTo(server, SPLITS)).toHaveLength(0);
  });

  it('D66, FM-BK-6: another input after a lost answer: the booking nobody knows about stays named', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: oneFlour() });
    loseAnswers(server, SPLITS);
    await chooseProduct(user, 'Flour');
    await choicesRead();
    await user.type(amount(1), '250');
    await pageBecomes(() => expect(rest()).not.toEqual([]));
    await book(user);
    await said('Nobody knows whether this was booked.');
    await user.selectOptions(location(1), 'Freezer');
    await book(user);
    await said('The server did not answer to an earlier booking of this form: nobody knows whether it was booked.');
    expect(state.transactions).toHaveLength(1);
  });
});

describe('an entry somebody else changes (D59, D66)', () => {
  const opening = async (arrange = oneFlour()) => {
    const page = await renderBooking(PAGE, { arrange });
    await chooseProduct(page.user, 'Flour');
    await choicesRead();
    await page.user.type(amount(1), '250');
    await pageBecomes(() => expect(rest()).toEqual(['1,000 g stays in this entry: Pantry']));
    return page;
  };

  it('D59, D72: the preview names the version shown: an entry somebody has changed is read again and shown, which is said once; the next press books that', async () => {
    const { user, server, state } = await opening();
    Object.assign(entry(state, 103), { location: { id: 1, name: 'Fridge' }, version: 4 });
    await user.type(amount(1), '{Backspace}5');
    await said('The stock entry has changed in the meantime. This is how it is now.');
    expect(await sent(server.requestsTo('POST', SPLITS)[1])).toMatchObject({ version: 3 });
    await pageBecomes(() => expect(rest()).toEqual(['995 g stays in this entry: Fridge']));
    expect(await sent(server.requestsTo('POST', SPLITS).at(-1))).toMatchObject({ version: 4 });
    await book(user);
    await confirmation('Split: 255 g Flour');
    expect(bookingsTo(server, SPLITS)).toHaveLength(1);
  });

  it('D59: moved and dated by others: nothing is booked, the part follows the entry, the amount stays; the next press books that', async () => {
    const { user, server, state } = await opening();
    Object.assign(entry(state, 103), { location: { id: 1, name: 'Fridge' }, dueDate: '2027-02-03', version: entry(state, 103).version + 1 });
    await book(user);
    await said('the stock entry has changed in the meantime');
    expect(state.transactions).toHaveLength(0);
    expect(amount(1)).toHaveValue('250');
    await pageBecomes(() => expect(location(1)).toHaveDisplayValue('Fridge'));
    expect(due(1)).toHaveValue('2027-02-03');
    await pageBecomes(() => expect(rest()).toEqual(['1,000 g stays in this entry: Fridge']));
    await book(user);
    await confirmation('Split: 250 g Flour');
    expect(await Promise.all(bookingsTo(server, SPLITS).map(sent)))
      .toMatchObject([{ version: 3 }, { version: 4, parts: [{ amount: 250, locationId: 1, dueDate: '2027-02-03' }] }]);
  });

  it('W03.7, D66: changed, but the entries cannot be read: the stock page is told, and nothing is booked until the entry is shown', async () => {
    const { user, server, booking: state } = await renderEntries();
    await openFromButton(user, `Split: ${FLOUR}`, 'Split');
    await choicesRead();
    await user.type(amount(1), '250');
    await pageBecomes(() => expect(rest()).toEqual(['1,000 g stays in this entry: Pantry']));
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    Object.assign(entry(state, 103), { dueDate: '2027-02-03', version: entry(state, 103).version + 1 });
    const answer = server.handlerFor('GET', ENTRIES);
    server.on('GET', ENTRIES, () => problem(503, 'UNAVAILABLE'));
    for (let press = 1; press <= 2; press += 1) { // the form shows what the page handed over
      await book(user);
      await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + press));
      await said('how it is now could not be loaded');
    }
    expect(state.transactions).toHaveLength(0);
    server.on('GET', ENTRIES, answer);
    await book(user);
    await said('It is shown as it is now');
    await pageBecomes(() => expect(due(1)).toHaveValue('2027-02-03'));
    expect(state.transactions).toHaveLength(0);
  });

  it('D59, D66: on the page of its own, too, nothing is booked while the entry is not shown', async () => {
    const { user, server, state } = await opening();
    Object.assign(entry(state, 103), { dueDate: '2027-02-03', version: entry(state, 103).version + 1 });
    server.on('GET', ENTRIES, () => problem(503, 'UNAVAILABLE'));
    await book(user);
    await said('how it is now could not be loaded');
    await pageBecomes(() => expect(due(1)).toHaveValue('2027-02-03')); // the preview knows it already
    await book(user);
    await said('whether the stock entry is still as shown could not be checked');
    expect(state.transactions).toHaveLength(0);
  });

  it('D57: an entry used up meanwhile: said, nothing booked, the focus stays in the form', async () => {
    const { user, state } = await opening();
    useUp(state, 103);
    await book(user);
    await said('this stock entry is no longer in stock');
    await pageBecomes(() => expect(screen.queryByRole('radiogroup', { name: 'Stock entry' })).toBeNull());
    expect(document.body).not.toHaveFocus();
    expect(state.transactions).toHaveLength(0);
  });
});

describe('from the stock page (W03.3, W19.1)', () => {
  it('Q-UX-1, W20.2: filled in and booked with the keyboard alone', async () => {
    const { user, server } = await renderEntries();
    const dialog = await openFromButton(user, `Split: ${FLOUR}`, 'Split');
    await pageBecomes(() => expect(within(dialog).getByRole('radio', { checked: true })).toHaveFocus());
    await choicesRead();
    keys.likePerson();
    await tabTo(user, () => amount(1));
    await user.keyboard('250');
    await chooseWithKeys(user, () => location(1), 'Fridge');
    await tabTo(user, () => opened(1));
    await user.keyboard(' ');
    await pageBecomes(() => expect(rest()).toEqual(['1,000 g stays in this entry: Pantry']));
    await tabTo(user, () => within(dialog).getByRole('button', { name: 'Split' }));
    await user.keyboard('{Enter}');
    await removed(dialog);
    await confirmation('Split: 250 g Flour');
    expect(await booked(server)).toMatchObject({ parts: [{ amount: 250, locationId: 1, opened: true }] });
  });

  it('W03.3: with its entry; read again once; "undo" joins the parts', async () => {
    const { user, server, booking } = await renderEntries();
    const dialog = await openFromButton(user, `Split: ${FLOUR}`, 'Split');
    await pageBecomes(() => expect(within(dialog).getByRole('radio', { checked: true })).toHaveFocus());
    await user.type(amount(1), '250');
    await pageBecomes(() => expect(rest()).toEqual(['1,000 g stays in this entry: Pantry']));
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await book(user);
    await removed(dialog);
    const notice = await confirmation('Split: 250 g Flour');
    await onPage(() => screen.queryByRole('button', { name: /^Actions for Flour, 1,000.g/ }));
    expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1);
    expect(document.body).not.toHaveFocus();
    await user.click(within(notice).getByRole('button', { name: /Undo/ }));
    await onPage(() => screen.queryByRole('button', { name: /^Actions for Flour, 1,250.g/ }));
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1);
    expect(booking.stock.products[1]?.entries).toHaveLength(2);
  });

  it('W04.4, Q-UX-1: Enter books nothing, a scan changes nothing, Escape asks first', async () => {
    const { user, server } = await renderEntries();
    const dialog = await openFromButton(user, `Split: ${FLOUR}`, 'Split');
    keys.likePerson();
    amount(1).focus();
    await user.keyboard('5{Enter}');
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await said('The scanned code 4001234567893 was not used');
    expect(amount(1)).toHaveValue('5');
    expect(bookingsTo(server, SPLITS)).toHaveLength(0);
    keys.likePerson();
    await user.keyboard('{Escape}');
    await discardInput(user);
    await removed(dialog);
  });
});

describe('German (Q-I18N)', () => {
  it('Q-I18N, W20.2: amounts of the language', async () => {
    const { user } = await renderBooking(PAGE, { german: true, arrange: oneFlour() });
    await chooseProduct(user, 'Flour');
    await user.type(screen.getByRole('textbox', { name: 'Menge' }), '0,5');
    await said('0,5 g werden ein eigener Satz');
    await said('1.249,5 g bleiben in diesem Satz: Pantry');
    await pressButton(user, 'Trennen');
    await confirmation('Getrennt: 0,5 g Flour');
  });
});
