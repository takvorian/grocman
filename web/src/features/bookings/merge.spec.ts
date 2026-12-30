import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { StockEntryResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import {
  type BookingPageOptions, changeAndChangeBack, chooseWithKeys, confirmation, confirmed, deactivate, discardInput,
  effectOf, expectRepetition, findProduct, openedDialog, pressButton, renderBooking, renderEntries, said, tabTo,
} from '@/test/booking/bookingPages';
import { bookingsTo, ENTRIES, entriesOf, isBooking, loseAnswers, reversalOf, useUp, type BookingState } from '@/test/booking/bookingServer';
import { holdBookings, type HeldRequests } from '@/test/booking/heldBookings';
import { MERGES } from '@/test/booking/mergeServer';
import { onPage, pageBecomes, removed } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { LOCATIONS_PATH } from '@/test/locations/locationsServer';
import { problem } from '@/test/masterData/masterDataServer';
import { plain, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { named, READER } from '@/test/stock/stockPages';
import { COOKED, STOCK_PATH, stockedEntry } from '@/test/stock/stockServer';

const PAGE = '/bookings/merge';
const keys = simulateKeys();
const LARGE = 'Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI, due 12/20/2026';
const SMALL = 'Milk, 500 ml, Fridge, Opened, purchased 12/15/2026, due 12/29/2026';
/** Of the dialog; the page behind it has fields of the same names. */
const form = () => within(screen.queryByRole('dialog') ?? document.body);
const entryBoxes = () => within(screen.getByRole('group', { name: /^(Stock entries|Bestandssätze)$/ })).getAllByRole('checkbox');
const box = (name: RegExp) => within(screen.getByRole('group', { name: 'Stock entries' })).getByRole('checkbox', { name });
const target = (name: RegExp) => within(screen.getByRole('radiogroup', { name: 'Into this container' })).getByRole('radio', { name });
const location = () => form().getByRole('combobox', { name: 'Location' });
const rule = (name: RegExp) => within(screen.getByRole('radiogroup', { name: 'Which due date counts' })).getByRole('radio', { name });
const due = () => form().getByLabelText(/^Due date/);
const chill = () => form().getByLabelText('Chill from');
const openedBox = () => form().getByRole('checkbox', { name: 'Opened' });
const OPENED_SHARE = 'One of the entries is opened, so the result is, too.';
const freezeAnyway = () => screen.queryByRole('checkbox', { name: 'Freeze it anyway' });
const effect = () => effectOf('What merging changes');
const book = (user: User) => user.click(within(screen.queryByRole('dialog') ?? document.body).getByRole('button', { name: 'Merge' }));
const booked = async (server: FakeServer) => sent(bookingsTo(server, MERGES).at(-1));
const entry = (state: BookingState, id: number) => entriesOf(state).find((one) => one.id === id) as StockEntryResponse;
const seen = (first = 3, second = 3) => [{ stockEntryId: 101, version: first }, { stockEntryId: 102, version: second }];
const byId = (left: { stockEntryId: number }, right: { stockEntryId: number }) => left.stockEntryId - right.stockEntryId;
const DONE = 'Merged: 1,500 ml Milk';
const UNSEEN = 'the booking changes more than what you have entered';

/** The page with both entries of Milk chosen, and what the server proposes for them. */
async function renderMilk(arrange: NonNullable<BookingPageOptions['arrange']> = () => undefined) {
  const app = await renderBooking(PAGE, { arrange });
  await findProduct(app.user, 'Milk');
  await onPage(() => screen.queryByRole('group', { name: 'Stock entries' }));
  await pageBecomes(() => expect(entryBoxes()).toHaveLength(entriesOf(app.state).filter(({ product }) => product.id === 1).length));
  await app.user.click(box(/1,000\sml/));
  await app.user.click(box(/500\sml/));
  return app;
}
const pantry = (state: BookingState, more: Partial<StockEntryResponse>): void => {
  state.stock.products[0]?.entries.push(stockedEntry(108, { id: 1, name: 'Milk' }, 'Pantry', { amount: 200, unit: entry(state, 101).stockAmount.unit }, more));
};
/** The server cannot be asked for a preview; it books nevertheless. */
function failPreviews(fake: FakeServer): void {
  const answer = fake.handlerFor('POST', MERGES);
  fake.on('POST', MERGES, (request) => (isBooking(request) ? answer(request) : problem(503, 'UNAVAILABLE')));
}
const proposed = () => pageBecomes(() => expect(due()).toHaveValue('2026-12-20'));
/** The dialog of the stock page for both entries of Milk. */
async function openMerge(options: BookingPageOptions = {}) {
  const app = await renderEntries(options);
  await app.user.click(screen.getByRole('checkbox', { name: named(`Mark ${LARGE}`) }));
  await app.user.click(screen.getByRole('checkbox', { name: named(`Mark ${SMALL}`) }));
  await pressButton(app.user, 'Merge: Milk');
  return { ...app, dialog: await openedDialog('Merge') };
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('the merge (W20.3, FM-BK-14)', () => {
  it('W20.3, W00.2: entries of one product become one; target, location and due date are proposed and booked as shown', async () => {
    const { user, server, state } = await renderMilk();
    expect(screen.getByRole('heading', { level: 1, name: 'Merge' })).toBeInTheDocument();
    await proposed();
    expect(target(/ALDI/)).toBeChecked();
    expect(location()).toHaveDisplayValue('Fridge');
    expect(location()).toHaveAccessibleDescription('Proposed');
    expect(rule(/earliest: 12\/20\/2026/)).toBeChecked();
    expect(effect()).toEqual(['The stock entries become one: 1,500 ml', 'Value: €1.79 (€0.0012 per ml)', 'It counts as opened',
      'No container and no tare: the chosen entry has none', 'The store is emptied: the entries do not agree on it',
      expect.stringMatching(/^Used up by this, no longer in stock: Fridge · opened · bought 12\/15\/2026 \(500\sml/)]);
    await book(user);
    await confirmation(DONE);
    expect(confirmed()).toBe(DONE);
    const body = await booked(server) as { entries: { stockEntryId: number }[] };
    expect({ ...body, entries: [...body.entries].sort(byId) }).toEqual({ useDefaults: false, targetEntryId: 101, locationId: 1, dueDate: '2026-12-20', opened: true, leaveEmpty: ['CHILL_FROM'], entries: seen() });
    expect(state.stock.products[0]?.entries.map((one) => one.entry.stockAmount.amount)).toEqual([1500]);
    expect(screen.getByRole('searchbox')).toHaveFocus();
  });

  it('FM-CT-4: into the container the user chooses: its tare and note stay, those of the others do not', async () => {
    const { user, server } = await renderMilk((state) => {
      Object.assign(entry(state, 101), { note: 'top shelf' });
      Object.assign(entry(state, 102), { containerType: { id: 1, name: 'Jar' }, tareWeight: 420 });
    });
    await proposed();
    expect(target(/Jar, tare 420 g/)).not.toBeChecked();
    await user.click(target(/Jar/));
    await said('Container of the chosen entry: Jar, tare 420 g');
    await said('The notes of the other entries are not taken over');
    await said('Purchase date: 12/14/2026');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ targetEntryId: 102 });
  });

  it('FM-BK-14: the latest or an own due date; a rule takes the own date back; without any date nothing is booked', async () => {
    const { user, server } = await renderMilk();
    await proposed();
    await user.click(rule(/latest: 12\/29\/2026/));
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    await user.clear(due());
    expect(rule(/Another date/)).toBeChecked();
    await book(user);
    expect(due()).toBeInvalid();
    expect(due()).toHaveFocus();
    await user.type(due(), '2026-12-24');
    await said('Due date: 12/20/2026 before, 12/24/2026 afterwards');
    await user.click(rule(/latest/));
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    await user.clear(due());
    await user.type(due(), '2026-12-24');
    await said('Due date: 12/20/2026 before, 12/24/2026 afterwards');
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'one jar');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ note: 'one jar', dueDate: '2026-12-24' });
    expect(await booked(server)).not.toHaveProperty('dueDateRule');
  });

  it('D61 (e): a share without a price takes it from the mixture: a warning names the entries, and taking them out ends it', async () => {
    const { user } = await renderMilk((state) => {
      delete entry(state, 102).value;
      state.stock.products[0]?.entries.push(stockedEntry(108, { id: 1, name: 'Milk' }, 'Pantry', { amount: 200, unit: entry(state, 101).stockAmount.unit }, { value: 0.2 }));
    });
    await user.click(box(/Pantry/));
    await said('The result will have no price and no value because these entries have no price: Fridge · opened · bought 12/15/2026 (500 ml');
    expect(effect().join()).not.toContain('Value');
    await user.click(box(/opened/));
    await said('Value: €1.39');
    expect(document.body).not.toHaveTextContent('will have no price');
  });

  it('D61 (e): without any price the value is unknown, and nothing is lost', async () => {
    await renderMilk((state) => {
      delete entry(state, 101).value;
      delete entry(state, 102).value;
    });
    await said('Value unknown: none of the entries has a price.');
    expect(document.body).not.toHaveTextContent('will have no price');
  });

  it('D61: a barcode the entries do not agree on is emptied', async () => {
    await renderMilk((state) => { entry(state, 101).productBarcodeId = 11; });
    await said('The barcode is emptied: the entries were not all bought with the same one');
  });

  it('W20.3, FM-CH-1, D62: the day to chill from is proposed, set and emptied, and booked as shown', async () => {
    const { user, server, state } = await renderMilk();
    await proposed();
    expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from');
    await user.click(rule(/latest/));
    await pageBecomes(() => expect(chill()).toHaveValue('2026-12-27'));
    expect(chill()).toHaveAccessibleDescription('Proposed');
    await user.clear(chill());
    await said('Due date: 12/20/2026 before, 12/29/2026 afterwards');
    await pageBecomes(() => expect(effect().join()).not.toContain('Chill from'));
    expect(chill()).toHaveValue('');
    await user.type(chill(), '2026-12-28');
    await said('Chill from: none before, 12/28/2026 afterwards');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ dueDate: '2026-12-29', chillFrom: '2026-12-28' });
    expect(await booked(server)).not.toHaveProperty('leaveEmpty');
    expect(entry(state, 101).chillFrom).toBe('2026-12-28');
  });

  it('W20.3, FM-CH-1, D62: an emptied day to chill from is booked empty, whatever the entries have', async () => {
    const { user, server, state } = await renderMilk((household) => { entry(household, 101).chillFrom = '2026-12-18'; });
    await pageBecomes(() => expect(chill()).toHaveValue('2026-12-18'));
    await user.clear(chill());
    await said('Chill from: 12/18/2026 before, none afterwards');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ leaveEmpty: ['CHILL_FROM'] });
    expect(entry(state, 101)).not.toHaveProperty('chillFrom');
  });

  it('W20.3, FM-BK-14, D61: with an opened entry the result is opened, and the box says why it cannot be changed', async () => {
    const { user, server } = await renderMilk((state) => { pantry(state, { value: 0.2 }); });
    await proposed();
    expect(openedBox()).toBeChecked();
    expect(openedBox()).toBeDisabled();
    expect(openedBox()).toHaveAccessibleDescription(OPENED_SHARE);
    await user.click(box(/Pantry/));
    await user.click(box(/500\sml/));
    await pageBecomes(() => expect(openedBox()).toBeEnabled());
    expect(openedBox()).not.toBeChecked();
    expect(openedBox()).not.toHaveAccessibleDescription(OPENED_SHARE);
    await said('The stock entries become one: 1,200 ml');
    await book(user);
    await confirmation('Merged: 1,200 ml Milk');
    expect(await booked(server)).toMatchObject({ opened: false });
  });

  it('Q-UX-1, D61: an entry opened by somebody else fixes the box while it has the focus: the focus stays in the form; what was entered goes with the last opened entry', async () => {
    const { user, state } = await renderMilk((household) => {
      entry(household, 102).opened = false;
      delete entry(household, 102).openedOn;
    });
    await proposed();
    await user.click(openedBox());
    await said('It counts as opened');
    expect(openedBox()).toHaveFocus();
    Object.assign(entry(state, 102), { opened: true, version: 4 });
    stockChanged();
    await pageBecomes(() => expect(openedBox()).toBeDisabled());
    expect(openedBox()).toBeChecked();
    await pageBecomes(() => expect(screen.getByRole('button', { name: 'Merge' }).closest('form')).toHaveFocus());
    Object.assign(entry(state, 102), { opened: false, version: 5 });
    stockChanged();
    await pageBecomes(() => expect(openedBox()).toBeEnabled());
    expect(openedBox()).not.toBeChecked();
  });

  it('FM-BK-14, D61: a tick taken away while the preview fails does not outlast the choice of an opened entry', async () => {
    let isDown = false;
    const { user } = await renderMilk((household, fake) => {
      entry(household, 102).opened = false;
      delete entry(household, 102).openedOn;
      pantry(household, { value: 0.2, opened: true });
      const answer = fake.handlerFor('POST', MERGES);
      fake.on('POST', MERGES, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
    });
    await proposed();
    await user.click(openedBox());
    await said('It counts as opened');
    isDown = true;
    await user.click(openedBox());
    await said('What would be booked could not be determined.');
    expect(openedBox()).not.toBeChecked();
    await user.click(box(/Pantry/));
    await pageBecomes(() => expect(openedBox()).toBeDisabled());
    expect(openedBox()).toBeChecked();
  });

  it('W20.3, FM-BK-14: without an opened entry the user says that it was opened, which moves the proposals; an opened entry takes that over', async () => {
    const { user, server, state } = await renderMilk((household) => {
      entry(household, 102).opened = false;
      delete entry(household, 102).openedOn;
      pantry(household, { value: 0.2, opened: true });
    });
    await proposed();
    expect(openedBox()).toBeEnabled();
    expect(openedBox()).not.toBeChecked();
    await user.click(openedBox());
    await said('It counts as opened');
    await user.click(box(/Pantry/));
    await pageBecomes(() => expect(openedBox()).toBeDisabled());
    expect(openedBox()).toBeChecked();
    await user.click(box(/Pantry/));
    await pageBecomes(() => expect(openedBox()).toBeEnabled());
    expect(openedBox()).not.toBeChecked(); // what was entered went with the choice there was
    await user.click(openedBox());
    await said('It counts as opened');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ opened: true });
    expect(entry(state, 101)).toMatchObject({ opened: true, openedOn: '2026-12-26' });
  });

  it('D35: what never expires has no due date to choose, unless an entry has one; then there is no own date', async () => {
    const { user, server } = await renderMilk((state) => {
      state.details[1] = { ...state.details[1], neverExpires: true, chillMode: 'NONE' };
      delete entry(state, 101).dueDate;
    });
    await pageBecomes(() => expect(rule(/earliest: 12\/29\/2026/)).toBeChecked());
    expect(screen.queryByRole('radio', { name: /Another date/ })).toBeNull();
    expect(screen.queryByLabelText(/^Due date/)).toBeNull();
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ dueDate: '2026-12-29' });
  });

  it('D35, Q-UX-1: the choice of the due date stays with its focus while the server is asked again, and when it cannot be asked', async () => {
    let previews: HeldRequests | undefined;
    let isDown = false;
    const { user } = await renderMilk((state, fake) => {
      state.details[1] = { ...state.details[1], neverExpires: true, chillMode: 'NONE' };
      const answer = fake.handlerFor('POST', MERGES);
      fake.on('POST', MERGES, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
      previews = holdBookings(fake, MERGES, 'preview');
    });
    await pageBecomes(() => expect(rule(/latest: 12\/29\/2026/)).toBeEnabled());
    previews?.arm();
    isDown = true;
    await user.click(rule(/latest/));
    expect(rule(/latest/)).toHaveFocus();
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    expect(rule(/latest/)).toHaveFocus();
    previews?.waiting[0]?.();
    await said('What would be booked could not be determined.');
    expect(rule(/latest/)).toBeChecked();
    expect(rule(/latest/)).toHaveFocus();
  });

  it('D35: the choice of the due date goes with the last entry that has one, and so does what was chosen', async () => {
    const { user, server } = await renderMilk((state) => {
      state.details[1] = { ...state.details[1], neverExpires: true, chillMode: 'NONE' };
      delete entry(state, 101).dueDate;
      pantry(state, { value: 0.2 });
    });
    await user.click(await onPage(() => screen.queryByRole('radio', { name: /latest: 12\/29\/2026/ })));
    await user.click(box(/Pantry/));
    await user.click(box(/opened/));
    expect(screen.queryByRole('radiogroup', { name: 'Which due date counts' })).toBeNull();
    await said('The stock entries become one: 1,200 ml');
    await book(user);
    await confirmation('Merged: 1,200 ml Milk');
    expect(await booked(server)).toMatchObject({ dueDateRule: 'EARLIEST' });
    expect(await booked(server)).not.toHaveProperty('dueDate');
  });

  it('FM-BK-14: entries without a due date: the mixture has none, which is said at the field', async () => {
    const { user, server } = await renderMilk((state) => {
      delete entry(state, 101).dueDate;
      delete entry(state, 102).dueDate;
    });
    await pageBecomes(() => expect(due()).toHaveAccessibleDescription('None of the entries has a due date: the result never expires'));
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ dueDateRule: 'EARLIEST' });
    expect(await booked(server)).not.toHaveProperty('dueDate');
  });

  it('FM-BK-12: into a freezer: what is not meant for it needs the confirmation', async () => {
    const { user, server } = await renderMilk((state) => { state.details[1] = { ...state.details[1], freezable: false }; });
    await proposed();
    await user.selectOptions(location(), 'Freezer');
    await said('It is frozen by this');
    await book(user);
    expect(freezeAnyway()).toBeInvalid();
    expect(freezeAnyway()).toHaveFocus();
    await user.click(freezeAnyway() as HTMLElement);
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ locationId: 2, confirmNotFreezable: true });
  });
});

describe('which entries go together (FM-BK-14)', () => {
  it('Q-UX-1: an entry whose state somebody has changed, taken out: the focus goes to the one beside it', async () => {
    const { user, state } = await renderMilk((state) => { pantry(state, { value: 0.2 }); });
    await user.click(box(/Pantry/));
    Object.assign(entry(state, 108), { state: COOKED, version: 4 });
    stockChanged();
    await pageBecomes(() => expect(box(/Pantry.*it is in another state/)).toBeChecked());
    await user.click(box(/Pantry/));
    expect(box(/Pantry/)).toBeDisabled();
    await pageBecomes(() => expect(box(/opened/)).toHaveFocus());
  });

  it('W20.3: an entry in another state, or alone in its state, cannot be chosen, and says why', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state) => {
      const unit = entry(state, 101).stockAmount.unit;
      state.stock.products[0]?.entries.push(...[108, 109].map((id) => stockedEntry(id, { id: 1, name: 'Milk' }, 'Pantry', { amount: id, unit }, { state: COOKED })),
        stockedEntry(110, { id: 1, name: 'Milk' }, 'Freezer', { amount: 100, unit }, { state: { id: 3, name: 'sliced', color: '#F3C623' } }));
    } });
    await findProduct(user, 'Milk');
    await pageBecomes(() => expect(box(/sliced.*no other stock entry in the same state/)).toBeDisabled());
    expect(box(/108\sml/)).toBeEnabled();
    await user.click(box(/ALDI/));
    expect(box(/108\sml.*it is in another state/)).toBeDisabled();
    expect(screen.queryByRole('radiogroup', { name: 'Into this container' })).toBeNull(); // one is not enough
    await book(user);
    expect(screen.getByRole('group', { name: 'Stock entries' })).toHaveTextContent('Please choose at least two stock entries.');
    expect(entryBoxes().some((one) => one === document.activeElement)).toBe(true);
    expect(server.requestsTo('POST', MERGES)).toHaveLength(0);
    await user.click(box(/ALDI/));
    expect(box(/108\sml/)).toBeEnabled();
  });

  it('W20.3: a product without two entries in one state has nothing to merge', async () => {
    const { user } = await renderBooking(PAGE);
    await findProduct(user, 'Flour');
    await said('There are no two stock entries of this product in the same state, so there is nothing to merge.');
    expect(screen.queryByRole('button', { name: 'Merge' })).toBeNull();
  });

  it('W20.3: the target taken out again is not kept', async () => {
    const { user } = await renderMilk((state) => {
      state.stock.products[0]?.entries.push(stockedEntry(108, { id: 1, name: 'Milk' }, 'Pantry', { amount: 200, unit: entry(state, 101).stockAmount.unit }, { value: 0.2 }));
    });
    await user.click(box(/Pantry/));
    await proposed();
    await user.click(target(/Pantry/));
    await user.click(box(/Pantry/));
    await pageBecomes(() => expect(target(/ALDI/)).toBeChecked());
  });
});

describe('entries somebody else changes (D59, D61, D66)', () => {
  const CHANGED = 'This time nothing was booked: stock entries have changed in the meantime.';

  it('FM-BK-6: a stale version is refused, the entry named and read again; the input stays, and the next press books what is shown', async () => {
    const { user, server, state } = await renderMilk();
    await proposed();
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'one jar');
    Object.assign(entry(state, 102), { stockAmount: { ...entry(state, 102).stockAmount, amount: 300 }, version: 4 });
    await book(user);
    await said(CHANGED);
    expect(state.transactions).toHaveLength(0);
    await pageBecomes(() => expect(box(/300\sml.*Has changed in the meantime/)).toBeChecked());
    expect(screen.getByRole('textbox', { name: 'Note' })).toHaveValue('one jar');
    expect(document.body).not.toHaveFocus();
    await said('The stock entries become one: 1,300 ml');
    await book(user);
    await confirmation('Merged: 1,300 ml Milk');
    const requests = bookingsTo(server, MERGES);
    expect((await sent(requests.at(-1)) as { entries: { stockEntryId: number }[] }).entries.sort(byId)).toEqual(seen(3, 4));
    expect(requests).toHaveLength(2);
  });

  it('D61: an entry used up meanwhile is refused, stays named, and is taken out by the user', async () => {
    const { user, state } = await renderMilk((state) => {
      state.stock.products[0]?.entries.push(stockedEntry(108, { id: 1, name: 'Milk' }, 'Pantry', { amount: 200, unit: entry(state, 101).stockAmount.unit }, { value: 0.2 }));
    });
    await user.click(box(/Pantry/));
    await proposed();
    useUp(state, 108);
    await book(user);
    await pageBecomes(() => expect(box(/Pantry.*No longer in stock/)).toBeChecked());
    expect(state.transactions).toHaveLength(0);
    await book(user);
    await pageBecomes(() => expect(screen.getByRole('group', { name: 'Stock entries' })).toHaveTextContent('A chosen stock entry is no longer in stock. Please take it out.'));
    await user.click(box(/Pantry/));
    expect(entryBoxes()).toHaveLength(2);
    await pageBecomes(() => expect(entryBoxes().at(-1)).toHaveFocus()); // Q-UX-1: the one beside it
    await said('The stock entries become one: 1,500 ml');
    await book(user);
    await confirmation(DONE);
  });

  it('D66: the entries cannot be read again: nothing is booked until they are shown', async () => {
    const { user, server, state } = await renderMilk();
    await proposed();
    Object.assign(entry(state, 102), { version: 4 });
    const answer = server.handlerFor('GET', ENTRIES);
    server.on('GET', ENTRIES, () => problem(503, 'UNAVAILABLE'));
    await book(user);
    await said(CHANGED);
    await said('The stock entries could not be loaded');
    await book(user);
    expect(state.transactions).toHaveLength(0);
    server.on('GET', ENTRIES, answer);
    await pressButton(user, 'Try again');
    await pageBecomes(() => expect(document.body).not.toHaveTextContent('The stock entries could not be loaded'));
    await proposed();
    await said('The stock entries become one: 1,500 ml');
    await book(user);
    await confirmation(DONE);
  });

  it('D61: a preview refused because an entry has changed reads the entries again, and says which', async () => {
    const { user, server, state } = await renderMilk();
    await proposed();
    Object.assign(entry(state, 102), { stockAmount: { ...entry(state, 102).stockAmount, amount: 300 }, version: 4 });
    await user.selectOptions(location(), 'Pantry');
    await pageBecomes(() => expect(box(/300\sml.*Has changed in the meantime/)).toBeChecked());
    await said('The stock entries become one: 1,300 ml');
    await book(user);
    await confirmation('Merged: 1,300 ml Milk');
    expect(bookingsTo(server, MERGES)).toHaveLength(1);
  });

  it('D61: another entry chosen while a preview is refused: the mark is at the entry the server named', async () => {
    let previews: HeldRequests | undefined;
    const { user, state } = await renderMilk((state, fake) => {
      pantry(state, { value: 0.2 });
      previews = holdBookings(fake, MERGES, 'preview');
    });
    await proposed();
    await user.click(box(/ALDI/));
    previews?.arm();
    Object.assign(entry(state, 108), { version: 4 });
    await user.click(box(/Pantry/));
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    await user.click(box(/ALDI/)); // above the two that were asked about
    previews?.waiting[0]?.();
    await pageBecomes(() => expect(box(/Pantry.*Has changed in the meantime/)).toBeChecked());
    expect(box(/opened/i)).toHaveAccessibleName(expect.not.stringContaining('Has changed'));
    await pageBecomes(() => expect(previews?.waiting.length).toBeGreaterThan(1));
    previews?.waiting.forEach((answer) => answer());
  });

  it('FM-L-1: the inactive location the target is in already can stay', async () => {
    const { user, server } = await renderMilk((_state, fake) => { deactivate(fake, LOCATIONS_PATH, 1); });
    await proposed();
    expect(location()).toHaveDisplayValue('Fridge (inactive)');
    await said('The stock entries become one: 1,500 ml');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ locationId: 1 });
  });

  it('FM-L-1: a location deactivated meanwhile is refused at its field', async () => {
    const { user, server, state } = await renderMilk();
    await proposed();
    await user.selectOptions(location(), 'Pantry');
    await said('Moves it from Fridge to Pantry');
    deactivate(server, LOCATIONS_PATH, 3);
    await book(user);
    await pageBecomes(() => expect(location()).toBeInvalid());
    expect(location()).toHaveFocus();
    expect(state.transactions).toHaveLength(0);
  });
});

describe('proposals and lost answers (FM-BK-6, D54, D66)', () => {
  it('D66: pressed right after a change: the due date nobody has seen is shown and named first', async () => {
    const { user, server } = await renderMilk();
    await proposed();
    await user.click(rule(/latest/));
    await book(user);
    await said('Please check them and book again. Changed: Due date, Chill from.');
    expect(bookingsTo(server, MERGES)).toHaveLength(0);
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    expect(chill()).toHaveValue('2026-12-27');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ dueDate: '2026-12-29' });
  });

  it('D61 (e), D66: that the price is lost must have been on the page before it is booked', async () => {
    // it changes no proposal: neither target nor location nor the earliest due date
    const { user, server } = await renderMilk((state) => { pantry(state, { dueDate: '2026-12-29' }); });
    await proposed();
    await said('Value: €1.79');
    await user.click(box(/Pantry/));
    await book(user);
    await said(UNSEEN);
    await said('The result will have no price and no value');
    expect(bookingsTo(server, MERGES)).toHaveLength(0);
    await book(user);
    await confirmation('Merged: 1,700 ml Milk');
  });

  it('D61, D66, D72: that it counts as opened and loses its store must have been on the page before it is booked', async () => {
    const { user, server } = await renderMilk((state) => {
      Object.assign(entry(state, 102), { opened: false, store: entry(state, 101).store });
      pantry(state, { dueDate: '2026-12-29', value: 0.2, opened: true, store: { id: 2, name: 'Market' } });
    });
    await proposed();
    await pageBecomes(() => expect(effect().join()).toContain('1,500 ml'));
    expect(effect().join()).not.toContain('It counts as opened');
    await user.click(box(/Pantry/));
    await book(user);
    await said(UNSEEN);
    expect(effect()).toEqual(expect.arrayContaining(['It counts as opened', 'The store is emptied: the entries do not agree on it']));
    expect(bookingsTo(server, MERGES)).toHaveLength(0);
    await book(user);
    await confirmation('Merged: 1,700 ml Milk');
  });

  it('D66, D72: after a preview that failed the effects are shown first, although every field is filled in', async () => {
    let isDown = true;
    const { user, server } = await renderMilk((_state, fake) => {
      const answer = fake.handlerFor('POST', MERGES);
      fake.on('POST', MERGES, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
    });
    await said('What would be booked could not be determined.');
    await user.click(target(/ALDI/));
    await user.selectOptions(location(), 'Fridge');
    await user.type(due(), '2026-12-24');
    await user.type(chill(), '2026-12-22');
    await said('What would be booked could not be determined.');
    isDown = false;
    await book(user);
    await said(UNSEEN);
    expect(effect().join()).toContain('It counts as opened');
    expect(bookingsTo(server, MERGES)).toHaveLength(0);
    await book(user);
    await confirmation(DONE);
  });

  it('FM-BK-12, D66: into the freezer and pressed at once: the confirmation is asked for, nothing is sent', async () => {
    const { user, server } = await renderMilk((state) => { state.details[1] = { ...state.details[1], freezable: false }; });
    await proposed();
    await user.selectOptions(location(), 'Freezer');
    expect(freezeAnyway()).toBeNull();
    await book(user);
    await said('Please check them and book again. Changed: Freeze it anyway.');
    expect(bookingsTo(server, MERGES)).toHaveLength(0);
    await user.click(await onPage(freezeAnyway));
    await book(user);
    await confirmation(DONE);
  });

  it('D66: a preview that failed has shown nothing: what the server proposes at the press is shown first', async () => {
    let isDown = true;
    const { user, server } = await renderMilk((_state, fake) => {
      const answer = fake.handlerFor('POST', MERGES);
      fake.on('POST', MERGES, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
    });
    await said('What would be booked could not be determined.');
    await user.click(target(/ALDI/));
    await user.selectOptions(location(), 'Fridge');
    isDown = false;
    await book(user);
    await said('Please check them and book again. Changed: Due date.');
    expect(bookingsTo(server, MERGES)).toHaveLength(0);
    await proposed();
    await book(user);
    await confirmation(DONE);
  });

  it('W19: what was said of an input before is not shown while the server is asked', async () => {
    let previews: HeldRequests | undefined;
    const { user } = await renderMilk((_state, fake) => { previews = holdBookings(fake, MERGES, 'preview'); });
    await proposed();
    previews?.arm();
    await user.selectOptions(location(), 'Pantry');
    await pageBecomes(() => expect(effect()).toEqual([]));
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    previews?.waiting[0]?.();
    await said('Moves it from Fridge to Pantry');
  });

  it('FM-BK-6, D54: a lost answer, then the same again: merged once, with the same key and body, though the entries are gone by then', async () => {
    const { user, server, state } = await renderMilk((_state, fake) => { loseAnswers(fake, MERGES); });
    await proposed();
    await book(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(box(/No longer in stock/)).toBeChecked());
    await book(user);
    await confirmation(DONE);
    const [first, second] = bookingsTo(server, MERGES);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-6, D54, D72: a lost answer, the input changed and changed back: the same request again, with the versions it was sent with', async () => {
    const { user, server, state } = await renderMilk((_state, fake) => { loseAnswers(fake, MERGES); });
    await proposed();
    await book(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(box(/1,500\sml/)).toBeChecked());
    await changeAndChangeBack(user);
    await book(user);
    await confirmation(DONE);
    await expectRepetition(server, MERGES);
    expect((await booked(server) as { entries: { stockEntryId: number; version: number }[] }).entries.sort(byId)).toEqual(seen());
    expect(state.transactions).toHaveLength(1);
  });

  it.each([
    ['other entries', (user: User) => user.click(box(/Pantry/)), '1,700 ml', { entries: [101, 102, 108], opened: false }],
    ['"opened"', (user: User) => user.click(openedBox()), 'It counts as opened', { entries: [101, 102], opened: true }],
  ] as const)('FM-BK-6, D54, FM-BK-14: %s after a lost answer make another booking', async (_name, change, shown, expected) => {
    let isLost = true;
    const { user, server } = await renderMilk((household, fake) => {
      entry(household, 102).opened = false;
      delete entry(household, 102).openedOn;
      pantry(household, { value: 0.2 });
      const answer = fake.handlerFor('POST', MERGES);
      fake.on('POST', MERGES, (request) => (isLost && isBooking(request) ? Promise.reject(new TypeError('no connection')) : answer(request)));
    });
    await proposed();
    await book(user);
    await said('Nobody knows whether this was booked.');
    isLost = false;
    await change(user);
    await said('What you have entered now would be booked in addition.');
    await said(shown);
    await book(user);
    await confirmation(/^Merged: /);
    const [first, second] = bookingsTo(server, MERGES);
    expect(second?.headers.get('Idempotency-Key')).not.toBe(first?.headers.get('Idempotency-Key'));
    const body = await sent(second) as { entries: { stockEntryId: number }[]; opened: boolean };
    expect({ entries: body.entries.map(({ stockEntryId }) => stockEntryId).sort(), opened: body.opened }).toEqual(expected);
  });

  it('FM-BK-6, D54, D72: a lost answer, then an input that differs: a booking of its own with the present versions', async () => {
    let isLost = true;
    const { user, server, state } = await renderMilk((_state, fake) => {
      const answer = fake.handlerFor('POST', MERGES);
      fake.on('POST', MERGES, (request) => (isLost && isBooking(request) ? Promise.reject(new TypeError('no connection')) : answer(request)));
    });
    await proposed();
    await book(user);
    await said('Nobody knows whether this was booked.');
    isLost = false;
    Object.assign(entry(state, 102), { version: 4 });
    stockChanged();
    await user.selectOptions(location(), 'Pantry');
    await said('Moves it from Fridge to Pantry');
    await book(user);
    await confirmation(DONE);
    const [first, second] = bookingsTo(server, MERGES);
    expect(second?.headers.get('Idempotency-Key')).not.toBe(first?.headers.get('Idempotency-Key'));
    expect((await booked(server) as { entries: { stockEntryId: number; version: number }[] }).entries.sort(byId)).toEqual(seen(3, 4));
  });

  it('D62, D66: the preview fails: the booking sets the day to chill from, which the field says; the day of the entries stays', async () => {
    const { user, server, state } = await renderMilk((household, fake) => {
      entry(household, 101).chillFrom = '2026-12-18';
      failPreviews(fake);
    });
    await said('What would be booked could not be determined.');
    expect(chill()).toHaveValue('');
    expect(chill()).toHaveAccessibleDescription('Empty: the booking sets the day');
    await user.click(target(/ALDI/));
    await user.selectOptions(location(), 'Fridge');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).not.toHaveProperty('leaveEmpty');
    expect(entry(state, 101).chillFrom).toBe('2026-12-18');
  });

  it('D62: the hint of a day known to be empty stays while the server is asked about the next input', async () => {
    let previews: HeldRequests | undefined;
    const { user } = await renderMilk((_state, fake) => { previews = holdBookings(fake, MERGES, 'preview'); });
    await proposed();
    await pageBecomes(() => expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from'));
    previews?.arm();
    await user.selectOptions(location(), 'Pantry');
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    expect(effect()).toEqual([]);
    expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from');
    previews?.waiting[0]?.();
    await said('Moves it from Fridge to Pantry');
    expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from');
  });

  it('D62: a day the user has emptied stays so with other entries, also when the preview fails', async () => {
    let isDown = false;
    const { user, server } = await renderMilk((household, fake) => {
      Object.assign(entry(household, 101), { chillFrom: '2026-12-19' });
      pantry(household, { value: 0.2, chillFrom: '2026-12-18' });
      const answer = fake.handlerFor('POST', MERGES);
      fake.on('POST', MERGES, (request) => (isDown && !isBooking(request) ? problem(503, 'UNAVAILABLE') : answer(request)));
    });
    await pageBecomes(() => expect(chill()).not.toHaveValue(''));
    isDown = true;
    await user.clear(chill());
    await user.click(box(/Pantry/));
    await said('What would be booked could not be determined.');
    expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from');
    await book(user);
    await said('This time nothing was booked');
    await book(user);
    await pageBecomes(() => expect(bookingsTo(server, MERGES)).toHaveLength(1));
    expect(await booked(server)).toMatchObject({ leaveEmpty: ['CHILL_FROM'] });
  });

  it('D62: what an answer said of other entries is not said of these: it is unknown again when the preview fails', async () => {
    let isDown = false;
    const { user } = await renderMilk((household, fake) => {
      pantry(household, { value: 0.2, chillFrom: '2026-12-18' });
      const answer = fake.handlerFor('POST', MERGES);
      fake.on('POST', MERGES, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
    });
    await pageBecomes(() => expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from'));
    isDown = true;
    await user.click(box(/Pantry/));
    await pageBecomes(() => expect(chill()).toHaveAccessibleDescription('Empty: the booking sets the day'));
  });

  it('FM-BK-6, D54, D35: a lost answer, then somebody takes the due date away: the choice stays, and the same press again books nothing twice', async () => {
    const { user, server, state } = await renderMilk((state, fake) => {
      state.details[1] = { ...state.details[1], neverExpires: true, chillMode: 'NONE' };
      delete entry(state, 101).dueDate;
      loseAnswers(fake, MERGES);
    });
    await user.click(await onPage(() => screen.queryByRole('radio', { name: /latest: 12\/29\/2026/ })));
    await user.click(target(/opened/));
    await said('The stock entries become one: 1,500 ml');
    await book(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(box(/1,500\sml/)).toBeChecked());
    delete entry(state, 102).dueDate;
    Object.assign(entry(state, 102), { version: 9, stockAmount: { ...entry(state, 102).stockAmount, amount: 1400 } });
    stockChanged();
    await pageBecomes(() => expect(box(/1,400\sml/)).toBeChecked());
    expect(rule(/latest/)).toBeChecked();
    await book(user);
    await confirmation(DONE);
    const [first, second] = bookingsTo(server, MERGES);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });
});

describe('the dialog of the stock page (W03.4, W03.6)', () => {
  it('FM-BK-14, D61: handed over with an opened entry while the preview fails: the box says what is booked', async () => {
    const { user, server, dialog } = await openMerge({ arrange: (_state, fake) => { failPreviews(fake); } });
    await said('What would be booked could not be determined.');
    expect(openedBox()).toBeDisabled();
    expect(openedBox()).toBeChecked();
    await user.click(target(/ALDI/));
    await user.selectOptions(location(), 'Fridge');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await removed(dialog);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ opened: true });
  });

  it('W03.4, W00.8: opened with the marked entries; booked, the list is read again once, and undone', async () => {
    const { user, server, booking: state, dialog } = await openMerge();
    expect(entryBoxes().map((one) => (one as HTMLInputElement).checked)).toEqual([true, true]);
    await proposed();
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await book(user);
    await removed(dialog);
    await confirmation(DONE);
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
    await pageBecomes(() => expect(document.body).not.toHaveFocus());
    await pressButton(user, 'Undo');
    await pageBecomes(() => expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1));
    await pageBecomes(() => expect([entry(state, 101).stockAmount.amount, entry(state, 102).stockAmount.amount]).toEqual([1000, 500]));
  });

  it('D61: a stale version in the dialog: the stock page is read again once, the dialog stays', async () => {
    const { user, server, booking: state, dialog } = await openMerge();
    await proposed();
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    entry(state, 101).version = 9;
    await book(user);
    await pageBecomes(() => expect(box(/ALDI.*Has changed in the meantime/)).toBeChecked());
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
    expect(dialog).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await removed(dialog);
    expect(state.transactions).toHaveLength(0);
  });

  it('W20.3: given up after an input it asks first', async () => {
    const { user, server, dialog } = await openMerge();
    await proposed();
    await user.selectOptions(location(), 'Pantry');
    await user.keyboard('{Escape}');
    await discardInput(user);
    await removed(dialog);
    expect(bookingsTo(server, MERGES)).toHaveLength(0);
  });

  it('Q-UX-1: with the keyboard alone; Enter in a field books nothing', async () => {
    const { user, server } = await openMerge();
    keys.likePerson();
    await proposed();
    await chooseWithKeys(user, location, 'Pantry');
    await tabTo(user, () => screen.getByRole('textbox', { name: 'Note' }));
    await user.keyboard('jar{Enter}');
    expect(bookingsTo(server, MERGES)).toHaveLength(0);
    await said('Moves it from Fridge to Pantry');
    await tabTo(user, () => within(screen.getByRole('dialog')).getByRole('button', { name: 'Merge' }));
    await user.keyboard('{Enter}');
    await confirmation(DONE);
  });

  it('W03.4, W20.3: marked entries that do not go together: said in place of the button', async () => {
    const { user } = await renderEntries();
    await user.click(screen.getByRole('checkbox', { name: named(`Mark ${LARGE}`) }));
    const marks = screen.getByRole('group', { name: 'Marked entries' });
    expect(marks).not.toHaveTextContent('cannot be merged');
    await user.click(screen.getByRole('checkbox', { name: (name) => plain(name).startsWith('Mark Stew') }));
    expect(marks).toHaveTextContent('The marked entries cannot be merged: only entries of the same product in the same state go together.');
    expect(screen.queryByRole('button', { name: /^Merge/ })).toBeNull();
  });

  it('Q-I18N-3: in German with German numbers and dates', async () => {
    const { user } = await renderBooking(PAGE, { german: true });
    await user.type(screen.getByRole('searchbox'), 'Milk{Enter}');
    await pageBecomes(() => expect(entryBoxes()).toHaveLength(2));
    for (const one of entryBoxes()) {
      await user.click(one);
    }
    await said('Die Bestandssätze werden zu einem: 1.500 ml');
    await pageBecomes(() => expect(screen.getByRole('radio', { name: /Die früheste: 20\.12\.2026/ })).toBeChecked());
  });

  it('Q-SEC-7: without the permission to book marked entries are not merged, and nothing is said about it', async () => {
    const { user } = await renderEntries({ permissions: READER });
    for (const of of [LARGE, SMALL]) {
      await user.click(screen.getByRole('checkbox', { name: named(`Mark ${of}`) }));
    }
    expect(screen.queryByRole('button', { name: /^Merge/ })).toBeNull();
    await user.click(screen.getByRole('checkbox', { name: (name) => plain(name).startsWith('Mark Stew') }));
    await user.click(screen.getByRole('checkbox', { name: named(`Mark ${SMALL}`) }));
    expect(document.body).not.toHaveTextContent('cannot be merged');
  });
});
