import { fireEvent, screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { StockEntriesPatchRequest, StockTransactionResponse } from '@/api';
import { bookingDone } from '@/shared/booking';
import { settle } from '@/test/app';
import { confirmation, pressButton, said, UNDOER } from '@/test/booking/bookingPages';
import { ENTRIES, isBooking, loseAnswers, reversalOf, type BookingState } from '@/test/booking/bookingServer';
import { entryPath } from '@/test/booking/entryServer';
import { cell, counted, planned, renderEntryTable, ROWS, shown } from '@/test/booking/entryTablePages';
import { onPage, pageBecomes, removed, routeIs } from '@/test/events';
import { problemResponse, type FakeServer } from '@/test/fakeServer';
import { invalid } from '@/test/masterData/masterDataServer';
import { signOut } from '@/test/notifications/notificationPages';
import { holdAnswers, lastQuery, plain, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { MILLILITRE } from '@/test/stock/stockServer';

const keys = simulateKeys();
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
  keys.likePerson();
});
afterEach(() => {
  vi.useRealTimers();
});

const view = () => within(screen.getByRole('dialog'));
const press = (user: User, name: string) => user.click(view().getByRole('button', { name }));
const previews = (server: FakeServer): Request[] => server.requestsTo('PATCH', ENTRIES).filter((request) => !isBooking(request));
const problems = () => plain(screen.getByRole('region', { name: /Nothing was saved|Cells of yours/ }).textContent);
const undoButton = (): HTMLElement => within(document.querySelector('.booked-notice') as HTMLElement).getByRole('button', { name: /^Undo/ });
/** Somebody else changes an entry. */
const elsewhere = (state: BookingState, id: number, changes: object): void => {
  const found = state.stock.products.flatMap(({ entries }) => entries).find(({ entry }) => entry.id === id);
  Object.assign(found!.entry, changes, { version: found!.entry.version + 1 });
};
/** The first save never reaches the server. */
function loseRequest(server: FakeServer): void {
  const answer = server.handlerFor('PATCH', ENTRIES);
  let isLost = false;
  server.on('PATCH', ENTRIES, (request) => {
    if (isBooking(request) && !isLost) {
      isLost = true;
      throw new TypeError('never arrived');
    }
    return answer(request);
  });
}

describe('a save of the table whose answer is lost (W06.6, FM-BK-6, D51, D54)', () => {
  it('FM-BK-6, D51: found to be carried out: the view says so, nothing in it changes, and the preview is not asked with old versions', async () => {
    const { user, enter, review, server, state, saves } = await renderEntryTable();
    loseAnswers(server, ENTRIES, 1, undefined, 'PATCH');
    await enter(ROWS.flour, 'Location', 'Freezer');
    await review();
    const asked = previews(server).length;
    await press(user, 'Save and book');
    await said('the stock entries hold everything that was sent: nothing is missing');
    expect(screen.getByRole('dialog')).not.toHaveTextContent('Nobody knows');
    const note = view().getByLabelText('Note');
    for (const field of [note, view().getByLabelText('Key of the transfer'), view().getByRole('checkbox', { name: /^Set due dates/ })]) {
      expect(field).toBeDisabled();
    }
    await user.type(note, 'x');
    await settle();
    expect(note).toHaveValue('');
    expect(previews(server)).toHaveLength(asked);
    expect(screen.getByRole('dialog')).toHaveTextContent('What was entered in this window stays as it was sent');
    expect(screen.queryByText(/Someone else|Nothing was saved/)).toBeNull();
    await press(user, 'Send again');
    await confirmation('Moved: 1,250 g Flour');
    const used = await Promise.all(saves().map(async (request) => [request.headers.get('Idempotency-Key'), await sent(request)]));
    expect(used).toHaveLength(2);
    expect(used[1]).toEqual(used[0]);
    expect(state.transactions.filter(({ type }) => type === 'TRANSFER')).toHaveLength(1);
  });

  it('FM-BK-6: while nobody knows, nothing in the view changes either; the repetition is the same request', async () => {
    const { user, enter, review, book, server, saves, entry } = await renderEntryTable();
    loseRequest(server);
    await enter(ROWS.flour, 'Location', 'Freezer');
    await review();
    const asked = previews(server).length;
    await press(user, 'Save and book');
    await said('Nobody knows whether this was booked.');
    await settle();
    expect(view().getByLabelText('Note')).toBeDisabled();
    expect(previews(server)).toHaveLength(asked);
    await book();
    expect(await sent(saves()[1])).toEqual(await sent(saves()[0]));
    expect(entry(103).location.name).toBe('Freezer');
  });

  it('FM-BK-6, W00.7: while it is sent again the view stays, the table takes no input, and leaving waits', async () => {
    const { user, enter, review, server, router, saves, entry } = await renderEntryTable();
    loseAnswers(server, ENTRIES, 1, undefined, 'PATCH');
    await enter(ROWS.flour, 'Location', 'Freezer');
    const dialog = await review();
    await press(user, 'Save and book');
    await said('nothing is missing');
    const held = holdAnswers('PATCH', ENTRIES, isBooking);
    held.before(server);
    await press(user, 'Send again');
    await pageBecomes(() => expect(saves()).toHaveLength(2));
    await user.click(view().getByRole('button', { name: 'Keep editing' }));
    await user.keyboard('{Escape}');
    await settle();
    expect(dialog).toBeInTheDocument();
    expect(screen.queryByText(/undone in the journal/)).toBeNull();
    await fireEvent.dblClick(cell('Flour, 1,250 g, Freezer', 'Note')); // behind the view, as a script or a late event could
    expect(within(screen.getByRole('grid', { hidden: true })).queryByRole('textbox', { hidden: true })).toBeNull();
    void router.push('/stock');
    await said('The page changes once the save is finished.');
    expect(router.currentRoute.value.path).toBe('/stock/entries');
    held.open();
    await routeIs(router, ({ path }) => expect(path).toBe('/stock'));
    expect(screen.queryByRole('alertdialog')).toBeNull();
    await confirmation('Moved: 1,250 g Flour');
    expect(entry(103).location.name).toBe('Freezer');
  });

  it('D51: a cell that was sent holds the value of somebody else: nobody knows, nothing is claimed, and the input stays', async () => {
    const held = holdAnswers('GET', entryPath(103));
    const { user, enter, review, server, state } = await renderEntryTable({ arrange: (_state, fake) => held.before(fake) });
    loseAnswers(server, ENTRIES, 1, undefined, 'PATCH');
    await enter(ROWS.flour, 'Location', 'Freezer');
    const dialog = await review();
    await press(user, 'Save and book');
    await said('Nobody knows whether this was booked.');
    elsewhere(state, 103, { location: { id: 1, name: 'Fridge' } });
    held.open();
    await pageBecomes(() => expect(shown('Flour, 1,250 g, Fridge', 'Location')).toBe('Freezer'));
    await settle();
    expect(dialog).toHaveTextContent('Nobody knows whether this was booked.');
    expect(screen.queryByText(/hold everything/)).toBeNull();
    await press(user, 'Keep editing');
    await removed(dialog);
    await counted('Changed cells: 1, entries: 1');
    expect(screen.queryByText(/hold everything/)).toBeNull();
  });

  it('D51: somebody else has made the same change, and the save never arrived: sending again says that nothing is missing', async () => {
    const { user, enter, review, server, state, entry } = await renderEntryTable();
    loseRequest(server);
    const answer = server.handlerFor('PATCH', ENTRIES);
    server.on('PATCH', ENTRIES, async (request) => {
      try {
        return await answer(request);
      } catch (error) {
        elsewhere(state, 103, { location: { id: 2, name: 'Freezer' } });
        throw error;
      }
    });
    await enter(ROWS.flour, 'Location', 'Freezer');
    const dialog = await review();
    await press(user, 'Save and book');
    await said('nothing is missing');
    await press(user, 'Send again');
    await removed(dialog);
    await said('Sending again saved nothing more, because nothing was left to save: the stock entries already held everything that was sent.');
    await counted('Changed cells: 0, entries: 0');
    expect(screen.queryByText(/Someone else|Nothing was saved|You have undone|in the journal/)).toBeNull();
    expect(entry(103).location.name).toBe('Freezer');
  });

  it('D51: a refused repetition ends the memory of the lost save: what others do afterwards is not taken for it', async () => {
    const { user, enter, review, server, state } = await renderEntryTable();
    loseRequest(server);
    await enter(ROWS.flour, 'Location', 'Freezer');
    const dialog = await review();
    await press(user, 'Save and book');
    await said('Nobody knows whether this was booked.');
    elsewhere(state, 103, { note: 'theirs' });
    await press(user, 'Save and book');
    await removed(dialog);
    await pageBecomes(() => expect(problems()).toContain('Someone else has changed or used up stock entries in the meantime: 1'));
    expect(problems()).not.toContain('You have undone');
    elsewhere(state, 103, { location: { id: 2, name: 'Freezer' } });
    await pressButton(user, 'Check and save');
    await user.click(within(await onPage(() => screen.queryByRole('alertdialog'))).getByRole('button', { name: 'Overwrite and go on' }));
    await counted('Changed cells: 0, entries: 0');
    expect(screen.queryByText(/hold everything/)).toBeNull();
    expect(plain(document.body.textContent)).toContain('it is not known who has changed stock entries since: 1');
  });

  it('D51, W06.6: "keep editing" after a save that was carried out: the page says so and leads to the journal', async () => {
    const { user, enter, review, server, router } = await renderEntryTable({ permissions: [...UNDOER, 'JOURNAL_READ'] });
    loseAnswers(server, ENTRIES, 1, undefined, 'PATCH');
    await enter(ROWS.flour, 'Location', 'Freezer');
    const dialog = await review();
    await press(user, 'Save and book');
    await said('nothing is missing, and nothing needs to be sent again');
    await press(user, 'Keep editing');
    await removed(dialog);
    await said('The server did not answer to the last save, but the stock entries hold everything that was sent');
    await counted('Changed cells: 0, entries: 0');
    expect(screen.queryByText(/Someone else|Nothing was saved/)).toBeNull();
    await user.click(screen.getByRole('link', { name: 'Open the journal' }));
    await routeIs(router, ({ path }) => expect(path).toBe('/journal'));
  });

  it('D51: given up before the entries are read: the page says what the reading has found; without a booking no journal', async () => {
    const held = holdAnswers('GET', entryPath(102));
    const { user, enter, review, server } = await renderEntryTable({ arrange: (_state, fake) => held.before(fake) });
    loseAnswers(server, ENTRIES, 1, undefined, 'PATCH');
    await enter(ROWS.milk, 'Note', 'blue lid');
    const dialog = await review();
    await press(user, 'Save');
    await said('Nobody knows whether this was booked.');
    await press(user, 'Keep editing');
    await removed(dialog);
    held.open();
    await said('nothing needs to be sent again');
    await counted('Changed cells: 0, entries: 0');
    expect(screen.queryByText(/undone in the journal/)).toBeNull();
  });

  it('D51: when the entries cannot be read at once, the next save finds out that it was carried out, and accuses nobody', async () => {
    const { user, enter, review, server } = await renderEntryTable();
    const answer = server.handlerFor('GET', entryPath(103));
    server.on('GET', entryPath(103), () => problemResponse(503, 'UNAVAILABLE', 'later'));
    loseAnswers(server, ENTRIES, 1, undefined, 'PATCH');
    await enter(ROWS.flour, 'Location', 'Freezer');
    const dialog = await review();
    await press(user, 'Save and book');
    await said('Nobody knows whether this was booked.');
    await press(user, 'Keep editing');
    await removed(dialog);
    await counted('Changed cells: 1, entries: 1');
    server.on('GET', entryPath(103), answer);
    await pressButton(user, 'Check and save');
    await said('nothing needs to be sent again');
    await counted('Changed cells: 0, entries: 0');
    expect(screen.queryByText(/Someone else|Nothing was saved/)).toBeNull();
  });

  it('D51: a cell the save changes beyond the input is nobody else\'s, either', async () => {
    const { user, enter, review, server, state } = await renderEntryTable();
    loseAnswers(server, ENTRIES, 1, undefined, 'PATCH');
    const answer = server.handlerFor('GET', entryPath(103));
    server.on('GET', entryPath(103), () => problemResponse(503, 'UNAVAILABLE', 'later'));
    await enter(ROWS.flour, 'Location', 'Freezer'); // the freezer sets the dates as well
    const dialog = await review();
    await press(user, 'Save and book');
    await said('Nobody knows whether this was booked.');
    await press(user, 'Keep editing');
    await removed(dialog);
    await enter(ROWS.flour, 'Due date', '02/01/2027');
    elsewhere(state, 103, { note: 'theirs' });
    server.on('GET', entryPath(103), answer);
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(problems()).toContain('Due date: The answer to your save was lost. The value is now: 03/26/2027'));
    expect(problems()).not.toContain('Due date: Someone else');
  });
});

describe('"undo" of the user under the open input of the table (W00.8, D51)', () => {
  async function movedFlour(options: Parameters<typeof renderEntryTable>[0] = {}) {
    const page = await renderEntryTable(options);
    await page.enter(ROWS.flour, 'Location', 'Freezer');
    await page.review();
    await page.book();
    await confirmation('Moved: 1,250 g Flour');
    return { ...page, FROZEN: 'Flour, 1,250 g, Freezer' };
  }

  it('D51, W00.8: the entry is as the undo has left it, the input stays, and nobody else is named', async () => {
    const { user, enter, review, book, body, entry, FROZEN } = await movedFlour();
    await enter(FROZEN, 'Note', 'mine');
    await enter(FROZEN, 'Location', 'Fridge');
    await user.click(undoButton());
    await confirmation('Undone.');
    await counted('Changed cells: 2, entries: 1');
    expect(screen.queryByText(/Someone else/)).toBeNull();
    await review();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(planned()[0]).toContain('Moves it from Pantry to Fridge');
    await book();
    expect((await body()).entries).toEqual([{ stockEntryId: 103, version: 5, locationId: 1, note: 'mine' }]);
    expect(entry(103)).toMatchObject({ location: { name: 'Fridge' }, note: 'mine' });
  });

  it('D51: what somebody else has changed besides stays theirs, and only that', async () => {
    const { user, enter, state, FROZEN } = await movedFlour();
    await enter(FROZEN, 'Note', 'mine');
    await enter(FROZEN, 'Location', 'Fridge');
    elsewhere(state, 103, { note: 'theirs' });
    const contents = state.contents.get('501/103');
    Object.assign(contents!, { note: 'theirs' });
    await user.click(undoButton());
    await pageBecomes(() => expect(problems()).toContain('Note: Someone else has changed this value to: theirs'));
    expect(problems()).not.toContain('Location: Someone else');
  });

  it('D51, W00.8: an entry the undone booking had made is gone, and its input can no longer be saved', async () => {
    const bought: StockTransactionResponse = { id: 501, type: 'PURCHASE', source: 'WEB', occurredAt: '2026-12-26T12:00:00Z', createdAt: '2026-12-26T12:00:00Z',
      rows: [{ id: 1, stockEntryId: 102, product: { id: 1, name: 'Milk' }, unit: MILLILITRE, entryCreated: true, amount: 500,
        amountNew: 500, locationTo: { id: 1, name: 'Fridge' }, openedNew: true }] };
    const { user, enter, server } = await renderEntryTable({ arrange: ({ transactions }) => { transactions.push(bought); } });
    bookingDone('purchase', { transaction: bought });
    await enter(ROWS.milk, 'Note', 'mine');
    await user.click(undoButton());
    await confirmation('Undone.');
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(problems()).toContain('This entry is no longer in stock. Its changes cannot be saved.'));
    expect(previews(server)).toHaveLength(0);
    expect(screen.queryByText(/Someone else/)).toBeNull();
  });

  it('D51, W00.8: "undo" while the view is open closes it with the reason, which is no other person', async () => {
    const { user, enter, review, FROZEN } = await movedFlour();
    await enter(FROZEN, 'Note', 'mine');
    const dialog = await review();
    await user.click(undoButton());
    await removed(dialog);
    await pageBecomes(() => expect(problems()).toContain('You have undone a booking that changed stock entries of this save: 1.'));
    expect(screen.queryByText(/Someone else/)).toBeNull();
    await counted('Changed cells: 1, entries: 1');
    await review();
    expect(planned()[0]).toContain('Note: none before, mine afterwards');
  });

  it('D51, FM-BK-6: an undo without an answer may have been carried out: then nobody is named', async () => {
    const { user, enter, server, FROZEN } = await movedFlour({ arrange: (_state, fake) => loseAnswers(fake, reversalOf(501)) });
    await enter(FROZEN, 'Note', 'mine');
    await enter(FROZEN, 'Location', 'Fridge');
    await user.click(undoButton());
    await confirmation('Nobody knows whether this was undone.');
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(problems()).toContain('it is not known who has changed stock entries since: 1'));
    expect(screen.queryByText(/Someone else/)).toBeNull();
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1);
  });

  it('D51, FM-BK-6: also when the undo without an answer has changed what the table can only show', async () => {
    const consumed: StockTransactionResponse = { id: 501, type: 'CONSUME', source: 'WEB', occurredAt: '2026-12-26T12:00:00Z', createdAt: '2026-12-26T12:00:00Z',
      rows: [{ id: 1, stockEntryId: 102, product: { id: 1, name: 'Milk' }, unit: MILLILITRE, entryCreated: false, amount: -100, amountOld: 600,
        amountNew: 500, locationFrom: { id: 1, name: 'Fridge' }, locationTo: { id: 1, name: 'Fridge' }, openedNew: true, dueDateOld: '2026-12-29' }] };
    const { user, enter, entry } = await renderEntryTable({ arrange: ({ transactions }, fake) => {
      transactions.push(consumed);
      loseAnswers(fake, reversalOf(501));
    } });
    bookingDone('consumption', { transaction: consumed });
    await enter(ROWS.milk, 'Note', 'mine');
    await user.click(undoButton());
    await confirmation('Nobody knows whether this was undone.');
    expect(entry(102).stockAmount.amount).toBe(600);
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(problems()).toContain('it is not known who has changed stock entries since: 1'));
    expect(screen.queryByText(/Someone else/)).toBeNull();
  });
});

describe('the view before saving (W06.6, D66)', () => {
  it('D66: nothing is sent before the view was shown once, also when it cannot be determined; "try again" asks again', async () => {
    const { user, enter, saves, server, book } = await renderEntryTable();
    const answer = server.handlerFor('PATCH', ENTRIES);
    server.on('PATCH', ENTRIES, () => problemResponse(503, 'UNAVAILABLE', 'later'));
    await enter(ROWS.flour, 'Location', 'Freezer');
    await pressButton(user, 'Check and save');
    await said('What would be booked could not be determined.');
    for (let press_ = 0; press_ < 2; press_ += 1) {
      await press(user, 'Determine what would be saved');
      await said('This time nothing was booked: what would be booked could not be determined.');
    }
    expect(saves()).toHaveLength(0);
    server.on('PATCH', ENTRIES, answer);
    await press(user, 'Determine what would be saved');
    await said('what would be booked has only now been determined');
    expect(planned()[0]).toContain('Moves it from Pantry to Freezer');
    expect(saves()).toHaveLength(0);
    await book();
    expect(saves()).toHaveLength(1);
  });

  it('D66: "try again" shows the view, and the next press saves', async () => {
    const { user, enter, saves, server, book } = await renderEntryTable();
    const answer = server.handlerFor('PATCH', ENTRIES);
    server.on('PATCH', ENTRIES, () => problemResponse(503, 'UNAVAILABLE', 'later'));
    await enter(ROWS.milk, 'Note', 'mine');
    await pressButton(user, 'Check and save');
    await said('What would be booked could not be determined.');
    server.on('PATCH', ENTRIES, answer);
    await press(user, 'Try again');
    await onPage(() => screen.queryByRole('list', { name: 'Changed stock entries' }));
    await book('Save');
    expect(saves()).toHaveLength(1);
  });

  it('FM-BK-4, W22.3: the key of the transfer is required when its type says so', async () => {
    const { user, enter, review, saves, book, body } = await renderEntryTable({ arrange: ({ types }) => {
      Object.assign(types.find(({ bookingType }) => bookingType === 'TRANSFER') ?? {}, { required: true });
    } });
    await enter(ROWS.flour, 'Location', 'Freezer');
    await review();
    await press(user, 'Save and book');
    const key = view().getByLabelText(/^Key of the transfer/);
    await pageBecomes(() => expect(key).toBeInvalid());
    expect(saves()).toHaveLength(0);
    await user.selectOptions(key, 'Tidying up');
    await book();
    expect((await body()).transferKeyId).toBe(88);
  });

  it('FM-BK-12: the time entered decides the day of freezing, also in the view', async () => {
    const { user, enter, review, server } = await renderEntryTable();
    await enter(ROWS.flour, 'Location', 'Freezer');
    await review();
    expect(planned()[0]).toContain('03/26/2027');
    const time = view().getByLabelText('Time');
    await user.clear(time);
    await user.type(time, '2026-12-20T10:00');
    await pageBecomes(() => expect(planned()[0]).toContain('03/20/2027'));
    expect((await sent(previews(server).at(-1)) as StockEntriesPatchRequest).occurredAt).toBe('2026-12-20T09:00:00.000Z');
  });

  it('FM-BK-4: a refused reason of the correction stands at its field, and the reasons are read again', async () => {
    const { user, enter, review, server } = await renderEntryTable();
    await enter(ROWS.cooked, 'Due date', '02/01/2027');
    await review();
    await user.selectOptions(view().getByLabelText(/^Reason of the correction/), 'Counted');
    const answer = server.handlerFor('PATCH', ENTRIES);
    server.on('PATCH', ENTRIES, (request) => (isBooking(request) ? invalid({ field: 'correctionKeyId', code: 'REFERENCE_INACTIVE' }) : answer(request)));
    await press(user, 'Save and book');
    await pageBecomes(() => expect(view().getByLabelText(/^Reason of the correction/)).toBeInvalid());
  });

  it('W06.6: each key is sent only with a booking of its kind', async () => {
    const { enter, review, book, body } = await renderEntryTable({ arrange: ({ types }) => {
      Object.assign(types.find(({ bookingType }) => bookingType === 'INVENTORY')?.keys[0] ?? {}, { isDefault: true });
      Object.assign(types.find(({ bookingType }) => bookingType === 'TRANSFER')?.keys[0] ?? {}, { isDefault: true });
    } });
    await enter(ROWS.flour, 'Location', 'Freezer');
    await review();
    await book();
    expect(await body()).toEqual({ transferKeyId: 88, useDefaults: true, entries: [{ stockEntryId: 103, version: 3, locationId: 2 }] });
    await enter(ROWS.cooked, 'Due date', '02/01/2027');
    await review();
    await book();
    expect(await body()).toEqual({ correctionKeyId: 85, useDefaults: true, entries: [{ stockEntryId: 104, version: 3, dueDate: '2027-02-01' }] });
    await enter(ROWS.milk, 'Note', 'mine');
    await review();
    await book('Save');
    expect(await body()).toEqual({ useDefaults: true, entries: [{ stockEntryId: 102, version: 3, note: 'mine' }] });
  });

  it('FM-BK-12, W06.6: when freezing sets a due date, the view names the way to keep the old one', async () => {
    const { user, enter, review } = await renderEntryTable();
    await enter(ROWS.cooked, 'Location', 'Freezer');
    await review();
    expect(screen.getByRole('dialog')).toHaveTextContent('enter the date again in a second save, or switch this off for the whole save');
    await user.click(view().getByRole('checkbox', { name: /^Set due dates/ }));
    await pageBecomes(() => expect(screen.getByRole('dialog')).not.toHaveTextContent('in a second save'));
  });
});

describe('what goes on while a save of the table runs (W00.7, W00.8)', () => {
  it('W00.8, W06.6: a save of the note alone tells the pages that the stock has changed', async () => {
    const { enter, review, book, server } = await renderEntryTable();
    await enter(ROWS.milk, 'Note', 'blue lid');
    await review();
    const reads = server.requestsTo('GET', ENTRIES).length;
    await book('Save');
    await pageBecomes(() => expect(server.requestsTo('GET', ENTRIES).length).toBeGreaterThan(reads));
    expect(lastQuery(server, ENTRIES)).toMatchObject({ page: '0' });
  });

  it('D51, W00.7: the table stays locked, and leaving waits, until the entries of a refused save are read again', async () => {
    const held = holdAnswers('GET', entryPath(102));
    const { user, enter, review, state, router } = await renderEntryTable({ arrange: (_state, fake) => held.before(fake) });
    await enter(ROWS.milk, 'Note', 'mine');
    const dialog = await review();
    elsewhere(state, 102, { note: 'theirs' });
    await press(user, 'Save');
    await removed(dialog);
    expect(screen.getByRole('button', { name: 'Check and save' })).toHaveAttribute('aria-busy', 'true');
    void router.push('/stock');
    await said('The page changes once the save is finished.');
    expect(screen.queryByRole('alertdialog')).toBeNull();
    held.open();
    const question = await onPage(() => screen.queryByRole('alertdialog'));
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    expect(screen.getByRole('button', { name: 'Check and save' })).not.toHaveAttribute('aria-busy', 'true');
    expect(shown(ROWS.milk, 'Note')).toBe('mine');
    expect(problems()).toContain('Someone else has changed this value to: theirs');
  });

  it('W00.7: leaving while the save is sent waits for its answer and then asks nothing; reloading asks until then', async () => {
    const held = holdAnswers('PATCH', ENTRIES, isBooking);
    const { user, enter, review, saves, router } = await renderEntryTable({ arrange: (_state, fake) => held.before(fake) });
    const asks = (): boolean => !window.dispatchEvent(new Event('beforeunload', { cancelable: true }));
    await enter(ROWS.milk, 'Note', 'mine');
    await review();
    await press(user, 'Save');
    await pageBecomes(() => expect(saves()).toHaveLength(1));
    expect(asks()).toBe(true);
    void router.push('/stock');
    await settle();
    expect(router.currentRoute.value.path).toBe('/stock/entries');
    held.open();
    await routeIs(router, ({ path }) => expect(path).toBe('/stock'));
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(asks()).toBe(false);
  });

  it('W00.7: signing out while the save is sent waits for its answer and then asks nothing', async () => {
    const held = holdAnswers('PATCH', ENTRIES, isBooking);
    const { user, enter, review, saves, router, server, entry } = await renderEntryTable({ arrange: (_state, fake) => held.before(fake) });
    await enter(ROWS.milk, 'Note', 'mine');
    await review();
    await press(user, 'Save');
    await pageBecomes(() => expect(saves()).toHaveLength(1));
    await signOut(user);
    await said('The page changes once the save is finished.');
    expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(0);
    held.open();
    await routeIs(router, ({ name }) => expect(name).toBe('login'));
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(entry(102).note).toBe('mine');
  });
});
