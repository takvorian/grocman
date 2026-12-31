import { fireEvent, screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clockMovesOn, confirmation, confirmed, discardInput, pressButton, renderStockForBooking, said } from '@/test/booking/bookingPages';
import { ENTRIES, loseAnswers, useUp, type BookingState } from '@/test/booking/bookingServer';
import { entryPath } from '@/test/booking/entryServer';
import { cell, counted, ENTRY_TABLE, planned, renderEntryTable, ROWS, shown } from '@/test/booking/entryTablePages';
import { settle } from '@/test/app';
import { onPage, pageBecomes, removed, titleShown } from '@/test/events';
import { problemResponse } from '@/test/fakeServer';
import { lastQuery, plain, sent } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { BOOKER, READER } from '@/test/stock/stockPages';

const keys = simulateKeys();
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
  keys.likePerson();
});
afterEach(() => {
  vi.useRealTimers();
});

const heads = () => within(screen.getByRole('grid')).getAllByRole('columnheader').slice(1).map(({ textContent }) => textContent.trim());
const names = () => screen.getAllByRole('rowheader').map(({ textContent }) => plain(textContent).trim());
/** What Ctrl+V does in a browser. */
const paste = (text: string) => fireEvent.paste(document.activeElement as Element, { clipboardData: { getData: () => text } });
const problems = () => plain(screen.getByRole('region', { name: /Nothing was saved|Cells of yours/ }).textContent);
/** Somebody else changes an entry. */
const elsewhere = (state: BookingState, id: number, changes: object): void => {
  const found = state.stock.products.flatMap(({ entries }) => entries).find(({ entry }) => entry.id === id);
  Object.assign(found!.entry, changes, { version: found!.entry.version + 1 });
};

describe('the table of stock entries (W06.6)', () => {
  it('W06.6, W06.1: every open entry with what tells it apart, which can only be read, and six cells to edit', async () => {
    const { user } = await renderEntryTable();
    expect(screen.getByRole('heading', { level: 1, name: 'Edit stock entries' })).toBeVisible();
    expect(heads()).toEqual(['Product', 'Amount', 'State', 'Opened', 'Purchased', 'Due date', 'Chill from', 'Location', 'Container type', 'Tare (g)', 'Note']);
    expect(names()).toEqual(['Milk 1,000 ml · Fridge · 12/20/2026', 'Milk 500 ml · Fridge · 12/29/2026', 'Flour 250 g · Fridge · cooked · 01/02/2027',
      'Cheese 200 g · Pantry · 02/01/2027', 'Cheese 300 g · Fridge · 02/03/2027', 'Stew 2 pcs · Freezer · 06/01/2027',
      'Flour 1,250 g · Pantry']); // by due date, the one without last
    expect(heads().slice(1, 8).map((head) => shown(ROWS.cooked, head))).toEqual(['250 g', 'cooked', 'No', '', '01/02/2027', '12/20/2026', 'Fridge']);
    expect(['Product', 'Amount', 'State', 'Opened', 'Purchased'].map((head) => cell(ROWS.milk, head).getAttribute('aria-readonly')))
      .toEqual(Array.from({ length: 5 }, () => 'true'));
    await user.click(cell(ROWS.milk, 'Opened'));
    await user.keyboard(' ');
    await counted('Changed cells: 0, entries: 0');
    await user.selectOptions(screen.getByLabelText('Column set'), 'Containers');
    expect(heads()).toEqual(['Product', 'Amount', 'Location', 'Container type', 'Tare (g)', 'Note']);
  });

  it('W06.6, FM-BK-11, FM-BK-16, FM-CT-2: one save of both kinds: shown before, booked as shown, undone from the last to the first', async () => {
    const { user, enter, review, book, saves, body, entry, server } = await renderEntryTable();
    await enter(ROWS.flour, 'Location', 'Freezer');
    await enter(ROWS.cooked, 'Due date', '02/01/2027');
    await enter(ROWS.milk, 'Container type', 'Clip jar 1 l');
    await enter(ROWS.milk, 'Note', 'blue lid');
    await counted('Changed cells: 4, entries: 3');
    const view = await review();
    expect(saves()).toHaveLength(0);
    const more = ' (not entered by you, follows from the change)';
    expect(planned()).toEqual([
      `Flour, 1,250 g, Pantry · bought 12/01/2026, never expires · Transfer | Moves it from Pantry to Freezer | It is frozen by this`
        + ` | Due date: none before, 03/26/2027 afterwards${more} | Chill from: none before, 03/24/2027 afterwards${more}`,
      `Flour, 250 g, Fridge · cooked, due 01/02/2027 · Correction | Due date: 01/02/2027 before, 02/01/2027 afterwards`
        + ` | Chill from: 12/20/2026 before, 01/30/2027 afterwards${more}`,
      `Milk, 500 ml, Fridge · opened · bought 12/15/2026, due 12/29/2026 · Without a booking | Container type: none before, Clip jar 1 l afterwards`
        + ` | Tare: none before, 345 g afterwards${more} | Note: none before, blue lid afterwards`]);
    expect(plain(within(view).getByText(/^Moved, booked/).parentElement?.textContent))
      .toBe('Moved, booked as a transfer: 1Dates set right, booked as a correction: 1Only container type, tare or note, saved without a booking: 1');
    await user.selectOptions(within(view).getByLabelText('Key of the transfer'), 'Tidying up');
    await user.selectOptions(within(view).getByLabelText(/^Reason of the correction/), 'Counted');
    await user.type(within(view).getByLabelText('Note'), 'spring cleaning');
    await book();
    expect(await body()).toEqual({ note: 'spring cleaning', transferKeyId: 88, correctionKeyId: 85, useDefaults: true, entries: [
      { stockEntryId: 103, version: 3, locationId: 2 }, { stockEntryId: 104, version: 3, dueDate: '2027-02-01' },
      { stockEntryId: 102, version: 3, containerTypeId: 1, note: 'blue lid' }] });
    expect(saves()[0]?.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
    expect(screen.getByText('Saved stock entries: 3')).toBeVisible();
    await counted('Changed cells: 0, entries: 0');
    await pageBecomes(() => expect(shown(ROWS.milk, 'Tare (g)')).toBe('345'));
    await confirmation('Moved: 1,250 g Flour');
    expect(confirmed()).toBe('Moved: 1,250 g Flour · Dates corrected: 250 g Flour');
    expect(document.querySelector('.booked-notice')).toHaveTextContent('Container type, tare and note stay as they were saved.');
    await user.click(within(document.querySelector('.booked-notice') as HTMLElement).getByRole('button', { name: /^Undo/ }));
    await pageBecomes(() => expect(entry(103).location.name).toBe('Pantry'));
    const undone = server.requests.filter(({ url }) => url.includes('/reversal'));
    expect(undone.map(({ url }) => new URL(url).pathname)).toEqual([502, 501].map((id) => `/api/v1/stock-transactions/${id}/reversal`));
    expect(entry(104).dueDate).toBe('2027-01-02');
    expect(entry(102)).toMatchObject({ note: 'blue lid', tareWeight: 345 });
    await pageBecomes(() => expect(shown(ROWS.flour, 'Location')).toBe('Pantry'));
  });

  it('W06.6, FM-CT-2: container, tare and note alone are saved without a booking: no key, no time, nothing to undo', async () => {
    const { enter, review, book, body, entry } = await renderEntryTable();
    await enter(ROWS.milk, 'Container type', 'Clip');
    await enter(ROWS.milk, 'Tare (g)', '301.5');
    const view = await review();
    expect(within(view).queryByRole('combobox')).toBeNull();
    expect(within(view).queryByLabelText('Note')).toBeNull();
    await book('Save');
    expect((await body()).entries).toEqual([{ stockEntryId: 102, version: 3, containerTypeId: 1, tareWeight: 301.5 }]);
    expect(entry(102)).toMatchObject({ tareWeight: 301.5, version: 4 });
    expect(screen.getByText('Saved stock entries: 1')).toBeVisible();
    expect(document.querySelector('.booked-notice')).toBeNull();
    await enter(ROWS.milk, 'Container type', '');
    await enter(ROWS.milk, 'Tare (g)', '');
    await review();
    await book('Save');
    expect((await body()).entries).toEqual([{ stockEntryId: 102, version: 4, containerTypeId: null, tareWeight: null }]);
  });

  it('W06.6, FM-BK-4, FM-BK-16: only a correction: its reason is required; the transfer has no field', async () => {
    const { user, enter, review, book, body, saves } = await renderEntryTable();
    await enter(ROWS.cheesePantry, 'Chill from', '');
    const view = await review();
    expect(within(view).queryByLabelText('Key of the transfer')).toBeNull();
    const reason = within(view).getByLabelText(/^Reason of the correction/);
    await user.click(within(view).getByRole('button', { name: 'Save and book' }));
    await pageBecomes(() => expect(reason).toBeInvalid());
    expect(saves()).toHaveLength(0);
    await user.selectOptions(reason, 'Shrinkage');
    await book();
    expect(await body()).toEqual({ correctionKeyId: 86, useDefaults: true, entries: [{ stockEntryId: 105, version: 3, chillFrom: null }] });
  });

  it('FM-BK-12, W06.6: what is not freezable is confirmed for each entry; without the freezer days the due date stays', async () => {
    const { user, enter, review, book, body, saves } = await renderEntryTable({ arrange: (state) => {
      state.details[2] = { ...state.details[2], freezable: false };
    } });
    await enter(ROWS.flour, 'Location', 'Freezer');
    await enter(ROWS.cooked, 'Location', 'Freezer');
    const view = await review();
    const confirmations = () => within(view).getAllByRole('checkbox', { name: 'Freeze it anyway' });
    expect(confirmations()).toHaveLength(2);
    expect(within(view).getByRole('group', { name: (name) => plain(name).startsWith(ROWS.cooked) })).toContainElement(confirmations()[1] as HTMLElement);
    expect(planned()[0]).toContain('03/26/2027');
    await user.click(confirmations()[0] as HTMLElement);
    await user.click(within(view).getByRole('button', { name: 'Save and book' }));
    await pageBecomes(() => expect(confirmations()[1]).toHaveFocus());
    expect(saves()).toHaveLength(0);
    await user.click(confirmations()[1] as HTMLElement);
    await user.click(within(view).getByRole('checkbox', { name: 'Set due dates by freezing and thawing days of the products' }));
    // pressed before the page can show what that changes: nothing is booked until it has been seen
    await user.click(within(view).getByRole('button', { name: 'Save and book' }));
    await said('what would be booked has only now been determined');
    expect(saves()).toHaveLength(0);
    expect(planned()[0]).not.toContain('Due date');
    await book();
    expect(await body()).toEqual({ useDefaults: false, entries: [
      { stockEntryId: 103, version: 3, locationId: 2, confirmNotFreezable: true }, { stockEntryId: 104, version: 3, locationId: 2, confirmNotFreezable: true }] });
  });

  it('W06.4, W06.6: a refusal closes the view and stands at its cell; the other changes stay', async () => {
    const { enter, user } = await renderEntryTable({ arrange: (state) => {
      state.details[2] = { ...state.details[2], neverExpires: true };
    } });
    await enter(ROWS.flour, 'Due date', '02/01/2027');
    await enter(ROWS.milk, 'Note', 'blue lid');
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(cell(ROWS.flour, 'Due date')).toHaveAttribute('aria-invalid', 'true'));
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(problems()).toContain('Nothing was saved. Your changes are still in the table.');
    expect(screen.getByRole('region', { name: /Nothing was saved/ })).toContainElement(document.activeElement as HTMLElement);
    await counted('Changed cells: 2, entries: 2');
  });

  it('D51, W06.6: someone else has changed an entry: read again, named with their value, asked before it is replaced', async () => {
    const { enter, user, book, body, state, entry } = await renderEntryTable();
    await enter(ROWS.milk, 'Note', 'mine');
    await enter(ROWS.stew, 'Note', 'also mine');
    elsewhere(state, 102, { note: 'theirs' });
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(problems()).toContain('Someone else has changed or used up stock entries in the meantime: 1'));
    expect(problems()).toContain('Someone else has changed this value to: theirs');
    expect(shown(ROWS.milk, 'Note')).toBe('mine');
    await pressButton(user, 'Check and save');
    const question = await onPage(() => screen.queryByRole('alertdialog'));
    expect(question).toHaveTextContent('Cells of this save in which it replaces or empties a value that someone else has saved in the meantime: 1');
    await user.click(within(question).getByRole('button', { name: 'Overwrite and go on' }));
    await onPage(() => screen.queryByRole('list', { name: 'Changed stock entries' }));
    expect(planned()[0]).toContain('Note: theirs before, mine afterwards');
    await book('Save');
    expect((await body()).entries).toEqual([{ stockEntryId: 102, version: 4, note: 'mine' }, { stockEntryId: 107, version: 3, note: 'also mine' }]);
    expect(entry(102).note).toBe('mine');
  });

  it('D51: changed after the view was shown: the save is refused and nothing of theirs is lost', async () => {
    const { enter, user, review, state, entry } = await renderEntryTable();
    await enter(ROWS.milk, 'Note', 'mine');
    const view = await review();
    elsewhere(state, 102, { note: 'theirs' });
    await user.click(within(view).getByRole('button', { name: 'Save' }));
    await removed(view);
    await pageBecomes(() => expect(problems()).toContain('Someone else has changed this value to: theirs'));
    expect(entry(102).note).toBe('theirs');
    await user.click(screen.getByRole('button', { name: /^Take the other value/ }));
    await counted('Changed cells: 0, entries: 0');
    expect(shown(ROWS.milk, 'Note')).toBe('theirs');
  });

  it('W06.6: an entry that is used up by now is named as such, and its changes are dropped on request', async () => {
    const { enter, user, state } = await renderEntryTable();
    await enter(ROWS.milk, 'Note', 'mine');
    useUp(state, 102);
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(problems()).toContain('This entry is no longer in stock. Its changes cannot be saved.'));
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(problems()).toContain('Please correct the marked cells'));
    await pressButton(user, 'Drop its changes');
    await counted('Changed cells: 0, entries: 0');
  });

  it('D51: entries that cannot be read after a conflict are read on request; until then the page says so', async () => {
    const { enter, user, state, server } = await renderEntryTable();
    await enter(ROWS.milk, 'Note', 'mine');
    elsewhere(state, 102, { note: 'theirs' });
    const answer = server.handlerFor('GET', entryPath(102));
    server.on('GET', entryPath(102), () => problemResponse(503, 'UNAVAILABLE', 'later'));
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(problems()).toContain('Their current state could not be read.'));
    server.on('GET', entryPath(102), answer);
    await pressButton(user, 'Try again');
    await pageBecomes(() => expect(problems()).toContain('Someone else has changed this value to: theirs'));
  });

  it('FM-BK-6, D54: after a lost answer the same save is repeated and booked once', async () => {
    const { enter, user, review, book, saves, server, state, entry } = await renderEntryTable();
    loseAnswers(server, ENTRIES, 1, undefined, 'PATCH');
    await enter(ROWS.flour, 'Location', 'Freezer');
    const view = await review();
    await user.click(within(view).getByRole('button', { name: 'Save and book' }));
    await said('Nobody knows whether this was booked.');
    expect(planned()[0]).toContain('Moves it from Pantry to Freezer');
    await settle();
    expect(screen.getByRole('dialog')).toBe(view);
    await book('Send again'); // the entries read meanwhile say that it was carried out
    const [first, second] = await Promise.all(saves().map(async (request) => [request.headers.get('Idempotency-Key'), await sent(request)]));
    expect(second).toEqual(first);
    expect(state.transactions.filter(({ type }) => type === 'TRANSFER')).toHaveLength(1);
    expect(entry(103)).toMatchObject({ version: 4, location: { name: 'Freezer' } });
    await counted('Changed cells: 0, entries: 0');
    await confirmation('Moved: 1,250 g Flour');
  });

  it('FM-BK-6, D51: given up after a lost answer: what was saved is shown as saved, and never called someone else\'s', async () => {
    const { enter, user, review, server } = await renderEntryTable();
    loseAnswers(server, ENTRIES, 1, undefined, 'PATCH');
    await enter(ROWS.flour, 'Location', 'Freezer'); // changes the dates as well
    const view = await review();
    await user.click(within(view).getByRole('button', { name: 'Save and book' }));
    await said('Nobody knows whether this was booked.');
    await user.click(within(view).getByRole('button', { name: 'Keep editing' }));
    await removed(view);
    await counted('Changed cells: 0, entries: 0');
    await pageBecomes(() => expect(shown('Flour, 1,250 g, Freezer', 'Due date')).toBe('03/26/2027'));
    expect(screen.queryByText(/Someone else/)).toBeNull();
  });

  it('FM-BK-6, D51: the save arrived without its answer and the entry was changed since: nobody is accused', async () => {
    const { enter, user, review, server, state } = await renderEntryTable();
    const answer = server.handlerFor('PATCH', ENTRIES);
    let isLost = false;
    server.on('PATCH', ENTRIES, async (request) => {
      if (request.url.includes('preview') || isLost) {
        return answer(request);
      }
      isLost = true;
      throw new TypeError('never arrived');
    });
    await enter(ROWS.milk, 'Note', 'mine');
    await enter(ROWS.milk, 'Tare (g)', '5');
    const view = await review();
    elsewhere(state, 102, { note: 'other' });
    await user.click(within(view).getByRole('button', { name: 'Save' }));
    await said('Nobody knows whether this was booked.');
    await user.click(within(view).getByRole('button', { name: 'Keep editing' }));
    await pageBecomes(() => expect(problems()).toContain('Tare (g): The answer to your save was lost. The value is now: empty'));
    expect(problems()).toContain('Note: Someone else has changed this value to: other'); // it is neither the old value nor the one sent
    await counted('Changed cells: 2, entries: 1');
  });

  it('FM-BK-11: more than 500 entries are saved in steps, which is said before; the rest stays open', async () => {
    const { user, review, book, body, state } = await renderEntryTable({ arrange: ({ stock }) => {
      const milk = stock.products[0];
      const [first] = milk?.entries ?? [];
      milk?.entries.splice(0, 2, ...Array.from({ length: 501 }, (_, index) => ({ ...structuredClone(first!),
        entry: { ...structuredClone(first!.entry), id: 1000 + index, dueDate: '2026-12-01' } })));
      stock.products.splice(1);
    } });
    await user.selectOptions(screen.getByLabelText(/per page/), '500');
    await pageBecomes(() => expect(names()).toHaveLength(500));
    await user.click(screen.getByRole('checkbox', { name: 'Select all rows on this page' }));
    await user.selectOptions(screen.getByLabelText('Field'), 'Note');
    await user.type(screen.getByLabelText('New value'), 'x');
    await user.click(screen.getByRole('button', { name: 'Apply to selection' }));
    await user.click(screen.getByRole('button', { name: /Next page/ }));
    await pageBecomes(() => expect(names()).toHaveLength(1));
    await user.click(screen.getAllByRole('gridcell').at(-1) as HTMLElement);
    await paste('x');
    const view = await review();
    expect(view).toHaveTextContent('501 stock entries are changed, but at most 500 can be saved together.');
    expect(planned()).toHaveLength(50);
    expect(view).toHaveTextContent('Not listed here: 450');
    await book('Save');
    expect((await body()).entries).toHaveLength(500);
    expect(screen.getByText('Stock entries with changes that are still open: 1')).toBeVisible();
    await counted('Changed cells: 1, entries: 1');
    expect(state.transactions).toHaveLength(0);
  }, 120_000);

  it('W06.2, W06.3: a pasted range, a value for the selected rows, undo and discard', async () => {
    const { user, saves } = await renderEntryTable();
    await user.click(cell(ROWS.cooked, 'Due date'));
    await paste('01/05/2027\t01/03/2027\tPantry\tScrew jar\t12.5\tlid');
    await counted('Changed cells: 6, entries: 1');
    expect(shown(ROWS.cooked, 'Location')).toBe('Pantry');
    await pressButton(user, 'Undo');
    await counted('Changed cells: 0, entries: 0');
    await user.click(screen.getByRole('checkbox', { name: (name) => plain(name).includes(ROWS.milk) }));
    await user.click(screen.getByRole('checkbox', { name: (name) => plain(name).includes(ROWS.stew) }));
    await user.selectOptions(screen.getByLabelText('Field'), 'Note');
    await user.type(screen.getByLabelText('New value'), '  ');
    await pressButton(user, 'Apply to selection'); // white space is no note, as when it is typed into a cell
    await counted('Changed cells: 0, entries: 0');
    await user.type(screen.getByLabelText('New value'), ' lid ');
    await pressButton(user, 'Apply to selection');
    await counted('Changed cells: 2, entries: 2');
    await user.dblClick(cell(ROWS.milk, 'Note'));
    expect(screen.getByRole<HTMLTextAreaElement>('textbox', { name: /Note/ }).value).toBe('lid'); // as it is kept, not as it is drawn
    await user.keyboard('{Escape}');
    await pressButton(user, 'Undo');
    await user.selectOptions(screen.getByLabelText('Field'), 'Location');
    await user.selectOptions(screen.getByLabelText('New value'), 'Pantry');
    await pressButton(user, 'Apply to selection');
    await counted('Changed cells: 2, entries: 2');
    await pressButton(user, 'Discard changes');
    await discardInput(user);
    await counted('Changed cells: 0, entries: 0');
    expect(saves()).toHaveLength(0);
  });

  it('W06.6: a wrong date, a tare below 0, a note that is too long and an inactive location never leave the table', async () => {
    const { user, enter, saves } = await renderEntryTable();
    await enter(ROWS.milk, 'Due date', 'soon');
    await enter(ROWS.milk, 'Tare (g)', '-1');
    await user.click(cell(ROWS.stew, 'Note'));
    await paste('x'.repeat(501));
    await enter(ROWS.stew, 'Location', 'Café shelf');
    await enter(ROWS.stew, 'Due date', '01/01/1899');
    for (const [entry, column] of [[ROWS.milk, 'Due date'], [ROWS.milk, 'Tare (g)'], [ROWS.stew, 'Note'], [ROWS.stew, 'Location'], [ROWS.stew, 'Due date']] as const) {
      expect(cell(entry, column), column).toHaveAttribute('aria-invalid', 'true');
    }
    await pressButton(user, 'Check and save');
    await pageBecomes(() => expect(problems()).toContain('Please correct the marked cells'));
    expect(problems()).toContain('“01/01/1899” cannot be stored: dates go from 01/01/1900 to 12/31/9999.');
    expect(problems()).toContain('“soon” is not a date like');
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(saves()).toHaveLength(0);
  });
});

describe('the way to the table of stock entries (W06.6, W03.1)', () => {
  it('W06.6, W03.1: the stock page hands over the location and a single state', async () => {
    const { user, router, server } = await renderStockForBooking({ permissions: BOOKER });
    await user.selectOptions(screen.getByRole('combobox', { name: 'Location' }), 'Fridge');
    await pressButton(user, 'Edit as table');
    await titleShown('Edit stock entries');
    expect(router.currentRoute.value.fullPath).toBe(`${ENTRY_TABLE}?location=1`);
    await pageBecomes(() => expect(lastQuery(server, ENTRIES)).toMatchObject({ locationId: '1', page: '0', size: '50', sort: 'dueDate,asc' }));
    await pressButton(user, 'Back to the stock');
    await titleShown('Stock');
  });

  it('W06.6: without STOCK_BOOK neither the way nor the page', async () => {
    await renderStockForBooking({ permissions: READER });
    expect(screen.queryByRole('button', { name: 'Edit as table' })).toBeNull();
  });

  it('Q-SEC-7: without STOCK_BOOK the address shows no table', async () => {
    const { server } = await renderEntryTable({ permissions: READER, ready: () => screen.queryByText('No access') });
    expect(screen.queryByRole('grid')).toBeNull();
    expect(server.requestsTo('GET', ENTRIES)).toHaveLength(0);
  });

  it('W06.6: filters and order are those of the endpoint; an address opens with its filters, which can be left', async () => {
    const { user, server } = await renderEntryTable({ address: `${ENTRY_TABLE}?location=1&state=1&containerType=2&product=2` , ready: () => screen.queryByRole('grid') });
    await pageBecomes(() => expect(lastQuery(server, ENTRIES)).toMatchObject({ locationId: '1', stateId: '1', containerTypeId: '2', productId: '2' }));
    await pressButton(user, 'Show with my filters');
    await pageBecomes(() => expect(lastQuery(server, ENTRIES)).not.toHaveProperty('locationId'));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Opened' }), 'Yes');
    await pageBecomes(() => expect(lastQuery(server, ENTRIES)).toMatchObject({ opened: 'true' }));
    await pageBecomes(() => expect(names()).toEqual(['Milk 500 ml · Fridge · 12/29/2026']));
    await user.click(within(screen.getByRole('columnheader', { name: /^Location/ })).getByRole('button'));
    await pageBecomes(() => expect(lastQuery(server, ENTRIES)).toMatchObject({ sort: 'location,asc' }));
  });

  it('W06.6, W06.3, W04.4: a scan into a cell is not used and said; an open editor keeps what the user typed, a cell without one stays', async () => {
    const { user } = await renderEntryTable();
    await user.click(cell(ROWS.milk, 'Note'));
    await user.keyboard('m');
    await clockMovesOn();
    await user.keyboard('ine');
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await said('The scanned code 4001234567893 was not used');
    keys.likePerson();
    expect(within(cell(ROWS.milk, 'Note')).getByRole('textbox')).toHaveValue('mine');
    await user.keyboard('{Enter}');
    expect(shown(ROWS.milk, 'Note')).toBe('mine');
    await counted('Changed cells: 1, entries: 1');
    await user.click(cell(ROWS.flour, 'Note'));
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await settle();
    expect(within(cell(ROWS.flour, 'Note')).queryByRole('textbox')).toBeNull();
    expect(cell(ROWS.flour, 'Note')).toHaveFocus();
    await counted('Changed cells: 1, entries: 1');
  });

  it('W06.6, W06.3: a hand scan onto a closed or an open cell of a date or a choice is taken back whole and said once', async () => {
    const { user } = await renderEntryTable();
    const scan = [...'4001234567893', '{Enter}'].map((key) => [key, 10] as const);
    for (const column of ['Due date', 'Location', 'Tare (g)']) {
      const before = shown(ROWS.milk, column);
      const field = () => cell(ROWS.milk, column).querySelector<HTMLInputElement>('input');
      await user.click(cell(ROWS.milk, column));
      await keys.withGaps(user, scan, clockMovesOn);
      await settle();
      expect([column, field(), shown(ROWS.milk, column)]).toEqual([column, null, before]);
      expect(cell(ROWS.milk, column)).toHaveFocus();
      await user.keyboard('{F2}');
      await clockMovesOn();
      const held = field()?.value;
      await keys.withGaps(user, scan, clockMovesOn);
      await settle();
      expect([column, field()?.value]).toEqual([column, held]);
      expect(field()).toHaveFocus();
      expect(screen.getAllByText(/^The scanned code 4001234567893 was not used/)).toHaveLength(1);
      await user.keyboard('{Escape}');
    }
    await counted('Changed cells: 0, entries: 0');
  });

  it('W06.6, W06.3: two keys 40 ms apart, then Enter: a choice closes, and the second Enter after an amount goes on', async () => {
    const { user } = await renderEntryTable();
    await user.click(cell(ROWS.milk, 'Location'));
    await keys.withGaps(user, [['f', 0], ['r', 40], ['{Enter}', 200]], clockMovesOn);
    expect(within(cell(ROWS.milk, 'Location')).queryByRole('combobox')).toBeNull();
    expect(cell(ROWS.cooked, 'Location')).toHaveFocus(); // the row below
    await user.click(cell(ROWS.milk, 'Tare (g)'));
    await keys.withGaps(user, [['1', 0], ['2', 40], ['{Enter}', 40], ['{Enter}', 200]], clockMovesOn);
    expect(shown(ROWS.milk, 'Tare (g)')).toBe('12');
    expect(cell(ROWS.cheesePantry, 'Tare (g)')).toHaveFocus(); // two rows below
  });

  it('W00.7, W06.6: leaving with open changes asks; the hand scanner presses nothing', async () => {
    const { user, enter, router, review } = await renderEntryTable();
    await enter(ROWS.milk, 'Note', 'mine');
    await pressButton(user, 'Back to the stock');
    await user.click(within(await onPage(() => screen.queryByRole('alertdialog'))).getByRole('button', { name: 'Keep editing' }));
    expect(router.currentRoute.value.path).toBe(ENTRY_TABLE);
    screen.getByRole('button', { name: 'Check and save' }).focus();
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await said('The scanned code 4001234567893 was not used');
    expect(screen.queryByRole('dialog')).toBeNull();
    keys.likePerson();
    const view = await review();
    within(view).getByRole('button', { name: 'Save' }).focus();
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await pageBecomes(() => expect(view).toHaveTextContent('The scanned code 4001234567893 was not used'));
    expect(screen.getByRole('dialog')).toBe(view);
  });

  it('Q-I18N-1, W06.6: in German', async () => {
    const { enter, review } = await renderEntryTable({ german: true });
    await enter('Flour, 1.250 g, Pantry', 'Lagerort', 'Freezer');
    const view = await review();
    expect(planned()[0]).toContain('nicht von Ihnen eingegeben, folgt aus der Änderung');
    expect(within(view).getByLabelText('Schlüssel der Umlagerung')).toBeVisible();
    await counted('Geänderte Zellen: 1, Sätze: 1');
  });
});
