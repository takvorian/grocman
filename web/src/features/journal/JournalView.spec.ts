import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { stockChanged } from '@/shared/booking';
import { EXPORT_REQUEST_TIMEOUT_MS } from '@/shared/list';
import { flushViewSaves } from '@/shared/list/viewMemory';
import { catchDownloads } from '@/test/downloads';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { installationSettings, type FakeServer } from '@/test/fakeServer';
import {
  cellOf, lineOf, lines, openJournal, renderJournal, sums, table, type JournalPageOptions,
} from '@/test/journal/journalPages';
import {
  EXPORT_PATH, JOURNAL_PATH, TOTALS_PATH, transactionPath, USERS_PATH,
} from '@/test/journal/journalServer';
import { LOCATIONS_PATH } from '@/test/locations/locationsServer';
import { problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, plain, type User } from '@/test/pageActions';
import { PRODUCTS_PATH } from '@/test/products/productsServer';

/** W21, FM-BK-18: the journal of the stock with its filters, sums and file. */
const VIEW = 'journal.list';
const PAGING = ['page', 'size', 'sort'];
const EVERY_LINE = ['12', '11', '10', '9', '8', '7', '6', '5', '4', '3', '2', '1'];

const select = (name: string) => screen.getByRole('combobox', { name });
const exportButton = () => screen.getByRole('button', { name: 'Export CSV' });

/** The filter parameters of the last request of a path. */
function filtersOf(server: FakeServer, path: string): string[] {
  const request = server.requestsTo('GET', path).at(-1);
  return [...new URL(request?.url ?? '').searchParams].filter(([name]) => !PAGING.includes(name)).map(([name, value]) => `${name}=${value}`);
}

/** Opens the folded choice of the booking types and ticks one. */
async function chooseType(user: User, name: string): Promise<void> {
  if (screen.queryByRole('checkbox', { name }) === null) {
    await user.click(screen.getByRole('button', { name: /^Booking type/ }));
  }
  await user.click(await screen.findByRole('checkbox', { name }));
}

let downloads: ReturnType<typeof catchDownloads>;
beforeEach(() => {
  downloads = catchDownloads();
});
afterEach(() => vi.restoreAllMocks());

describe('what the journal shows (W21.2)', () => {
  it('W21.1, Q-UX-1: the smallest widths fit 1280 px beside what no word can narrow; only below that do words widen a column', async () => {
    // Measured in Chromium at 1280 px: the table's region, and all of the table but the smallest widths (times, amounts, paddings, buttons).
    const [region, everythingElse, pixelsPerRem] = [976, 430, 15];
    await renderJournal();
    const cells = [...lineOf(1).querySelectorAll('.data-table__content--limited')];
    // the test page has no styles of components
    const source = (file: string) => readFileSync(resolve(import.meta.dirname, '../../shared/journal', file), 'utf8');
    expect(source('JournalList.vue')).toMatch(/@media \(max-width: 79\.99rem\) \{\s*\.journal :deep\(\.data-table__content--limited\) \{\s*overflow-wrap: break-word;/);
    expect(source('JournalReference.vue')).not.toContain('overflow-wrap');
    const smallest = cells.map((cell) => Number.parseFloat((cell as HTMLElement).style.minWidth));
    expect(smallest).toHaveLength(6); // type, key, product, location, reference, user
    expect(smallest.reduce((sum, width) => sum + width, 0) * pixelsPerRem + everythingElse).toBeLessThanOrEqual(region);
    expect(lineOf(1).querySelectorAll('.data-table__content--single-line')).toHaveLength(2);
    const markers = [...table().querySelectorAll('.ui-color-marker')]; // keys and states
    expect(markers.length).toBeGreaterThan(0);
    expect(markers.filter((marker) => !marker.classList.contains('ui-color-marker--wrapping'))).toEqual([]);
  });

  it('W21.1, W21.2: the latest booking first, with type, key, product, amount before and after, place, reference, user and source', async () => {
    await renderJournal();
    expect(lines()).toEqual(EVERY_LINE);
    expect(cellOf(1, 'Booking type')).toBe('Purchase');
    expect(cellOf(1, 'Key')).toBe('Weekly shopping');
    expect(cellOf(1, 'Product')).toBe('Milk');
    expect(cellOf(1, 'Amount')).toBe('1 pack');
    expect(cellOf(1, 'Reference')).toBe('Value: €1.19Note: From the market');
    expect(cellOf(2, 'Amount')).toBe('-0.2 pack1,000 ml → 800 ml');
    expect(cellOf(2, 'User')).toBe('Kim Web');
    expect(cellOf(4, 'Location')).toBe('Pantry → Fridge');
    expect(cellOf(3, 'Location')).toBe('Pantry');
    expect(cellOf(12, 'User')).toBe('Deleted user 9 App');
    expect(cellOf(12, 'Key')).toBe('–');
    expect(within(lineOf(2)).getByRole('link', { name: 'Milk' })).toHaveAttribute('href', '/products/1');
  });

  it('W21.2: a count says what was counted, a state change what went in; dates that changed say from and to', async () => {
    await renderJournal();
    expect(cellOf(8, 'Amount')).toBe('20 gcounted: 1.02 kg1,000 g → 1,020 g');
    expect(cellOf(8, 'Reference')).toMatch(/^Stocktaking.*Due date: .*2027 → none$/);
    expect(cellOf(10, 'Amount')).toBe('-100 gwent in: 100 g250 g → 150 g');
    expect(cellOf(11, 'Product')).toBe('Flourthawedbecomescooked');
    expect(cellOf(12, 'Reference')).toMatch(/^Recipe step/);
  });

  it('W21.2, FM-BK-15: the entry that came out of a part does not say that its amount went in', async () => {
    await renderJournal();
    expect(cellOf(11, 'Amount')).toBe('180 g');
  });

  it('W21.2, FM-BK-15: an entry changed as a whole says what went in, not what came out', async () => {
    await renderJournal('/journal', { arrange: ({ transactions }) => {
      const change = transactions.find(({ id }) => id === 508)!;
      change.rows = change.rows.slice(0, 1).map((row) => ({ ...row, amount: 200, amountOld: 250, amountNew: 450, enteredAmount: 250 }));
    } });
    expect(cellOf(10, 'Amount')).toBe('200 gwent in: 250 g250 g → 450 g');
  });

  it('W21.2, FM-BK-12: a part taken out says what was changed about it: dates, state and place of what it was taken from', async () => {
    await renderJournal();
    expect(cellOf(4, 'Reference')).toMatch(/^Due date: 01\/17\/2027 → 06\/26\/2027 ?Chill from: 01\/10\/2027 → none$/);
    expect(cellOf(11, 'Reference')).toBe('Due date: 06/26/2027 → none');
    expect(cellOf(3, 'Reference')).toBe('–');
    expect(cellOf(1, 'Reference')).not.toMatch(/Due date/); // bought, there was nothing before
  });

  it('W21.1: rows of one moment stand as the bookings do, the latest first; in the order of time the first one first', async () => {
    const { user, server } = await renderJournal();
    await user.click(within(table()).getByRole('button', { name: 'Time' }));
    await pageBecomes(() => expect(lines()).toEqual([...EVERY_LINE].reverse()));
    expect(new URL(server.requestsTo('GET', JOURNAL_PATH).at(-1)?.url ?? '').searchParams.getAll('sort')).toEqual(['occurredAt,asc']);
  });

  it('W21.2: stock that changes its state in place says from what to what; an entry moved whole says what it holds', async () => {
    await renderJournal('/journal', { arrange: ({ transactions }) => {
      const [, taken, moved] = transactions;
      Object.assign(taken?.rows[0] ?? {}, { stateFrom: { id: 1, name: 'cooked', color: '#7A3E8E' }, amount: 0, amountOld: 800 });
      Object.assign(moved?.rows[1] ?? {}, { entryCreated: false, amount: 0, amountOld: 250, stateTo: { id: 2, name: 'frozen', color: '#112233' } });
    } });
    expect(cellOf(2, 'Product')).toBe('Milkcookedbecomeswithout state');
    expect(cellOf(4, 'Product')).toBe('Flourwithout statebecomesfrozen');
    expect(cellOf(4, 'Amount')).toBe('250 g');
  });

  it('FM-BK-5: a booking entered later says when it was recorded; that can be a column of its own', async () => {
    const { user } = await renderJournal();
    expect(cellOf(1, 'Time')).toMatch(/^12\/20\/2026.*recorded 12\/21\/2026/);
    expect(cellOf(2, 'Time')).not.toMatch(/recorded/);
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    await user.click(screen.getByRole('checkbox', { name: 'Recorded' }));
    expect(cellOf(1, 'Recorded')).toMatch(/^12\/21\/2026/);
    await user.click(screen.getByRole('checkbox', { name: 'Source' }));
    expect([cellOf(2, 'Source'), cellOf(2, 'User')]).toEqual(['Web', 'Kim']); // not twice
  });

  it('Q-NF-5: times are those of the installation, not of the browser', async () => {
    await renderJournal('/journal', { before: (server) => {
      server.settings = installationSettings({ 'general.timeZone': 'America/New_York' });
    } });
    expect(cellOf(2, 'Time')).toMatch(/^12\/22\/2026.*6:30/);
  });

  it('W21.3: a reversed booking is struck through and says so in words; it and its reversal lead to each other', async () => {
    const { user, router } = await renderJournal();
    expect(lineOf(7).querySelectorAll('s')).toHaveLength(3); // time, product, amount
    expect(lineOf(8).querySelector('s')).toBeNull();
    expect(cellOf(7, 'Booking type')).toMatch(/^Spoilage ?reversed$/);
    expect(within(lineOf(9)).getByRole('link', { name: 'Reversal of this booking' })).toHaveAttribute('href', '/journal?transactionId=505');
    await user.click(within(lineOf(7)).getByRole('link', { name: /^Reversed 12\/25\/2026/ }));
    await routeIs(router, ({ query }) => expect(query).toEqual({ transactionId: '507' }));
    await pageBecomes(() => expect(lines()).toEqual(['9']));
    expect(document.body).not.toHaveFocus();
  });

  it('W21.4: without the pages of the products their names are no links', async () => {
    await renderJournal('/journal', { permissions: ['JOURNAL_READ'] });
    expect(within(table()).queryByRole('link', { name: 'Milk' })).toBeNull();
    expect(cellOf(2, 'Product')).toBe('Milk');
  });

  it('Q-I18N: German, with the numbers and dates of the language', async () => {
    await renderJournal('/journal', { german: true });
    expect(cellOf(2, 'Menge')).toBe('-0,2 pack1.000 ml → 800 ml');
    expect(cellOf(1, 'Zeit')).toMatch(/^20\.12\.2026.*erfasst 21\.12\.2026/);
    expect(cellOf(12, 'Benutzer')).toBe('Gelöschter Benutzer 9 App');
    expect(sums()['Verbrauch']).toBe('0,24 € | 300 ml | 1 Zeile ohne Preis ist im Wert nicht enthalten');
  });
});

describe('filters, sums and file ask for the same (W21.1, FM-BK-18)', () => {
  const FILTERS: [string, (user: User) => Promise<void>, string[], string[]][] = [
    ['period', async (user) => {
      await user.type(screen.getByLabelText('From'), '2026-12-23');
      await user.type(screen.getByLabelText('To'), '2026-12-24');
    }, ['from=2026-12-22T23:00:00.000Z', 'before=2026-12-24T23:00:00.000Z'], ['6', '5', '4', '3', '2']],
    ['booking types', async (user) => {
      await chooseType(user, 'Spoilage');
      await chooseType(user, 'Purchase');
    }, ['type=PURCHASE', 'type=SPOIL'], ['7', '1']],
    ['key', (user) => user.selectOptions(select('Key'), 'Mould (Spoilage reason)'), ['keyId=32'], ['7']],
    ['product', async (user) => {
      await user.type(select('Product'), 'chee{Enter}');
    }, ['productId=3'], ['9', '7', '6', '5']],
    ['location', (user) => user.selectOptions(select('Location'), 'Fridge'), ['locationId=1'], ['12', '11', '10', '4', '2', '1']],
    ['user', (user) => user.selectOptions(select('User'), 'Deleted user 9'), ['userId=9'], ['12']],
    ['source', (user) => user.selectOptions(select('Source'), 'API'), ['source=API'], ['8']],
    ['reversed bookings', (user) => user.selectOptions(select('Reversals'), 'Only reversed bookings'), ['reversed=true'], ['7']],
    ['reversals', (user) => user.selectOptions(select('Reversals'), 'Only reversals'), ['reversal=true'], ['9']],
    ['what counts', (user) => user.selectOptions(select('Reversals'), 'Hide reversed bookings and reversals'),
      ['reversed=false', 'reversal=false'], EVERY_LINE.filter((id) => !['7', '9'].includes(id))],
  ];

  it.each(FILTERS)('W21.1, FM-BK-18: %s', async (_name, choose, expected, rows) => {
    const { user, server } = await renderJournal();
    expect(filtersOf(server, JOURNAL_PATH)).toEqual([]);
    await onPage(() => screen.queryByRole('option', { name: 'Mould (Spoilage reason)' }));
    await choose(user);
    await pageBecomes(() => expect(lines()).toEqual(rows));
    expect(filtersOf(server, JOURNAL_PATH)).toEqual(expected);
    await pageBecomes(() => expect(filtersOf(server, TOTALS_PATH)).toEqual(expected));
    await user.click(exportButton());
    await pageBecomes(() => expect(downloads).toHaveLength(1));
    expect(filtersOf(server, EXPORT_PATH)).toEqual(expected);
    expect(downloads[0]?.text.trim().split('\r\n').map((line) => line.split(';')[0])).toEqual(rows);
  });

  it('Q-NF-5: the days of the period are those of the installation', async () => {
    const { user, server } = await renderJournal('/journal', { before: (fake) => {
      fake.settings = installationSettings({ 'general.timeZone': 'America/New_York' });
    } });
    await user.type(screen.getByLabelText('From'), '2026-12-23');
    await user.type(screen.getByLabelText('To'), '2026-12-24');
    await pageBecomes(() => expect(filtersOf(server, JOURNAL_PATH))
      .toEqual(['from=2026-12-23T05:00:00.000Z', 'before=2026-12-25T05:00:00.000Z']));
  });

  it('W21.1: the file may take as long as an export', async () => {
    const { user } = await renderJournal();
    const timers = vi.spyOn(globalThis, 'setTimeout');
    await user.click(exportButton());
    await pageBecomes(() => expect(downloads).toHaveLength(1));
    expect(timers.mock.calls.map(([, delay]) => delay)).toContain(EXPORT_REQUEST_TIMEOUT_MS);
  });

  it('W21.1, FM-BK-18: several filters together, and the order of the list for the file', async () => {
    const { user, server } = await renderJournal();
    await onPage(() => screen.queryByRole('option', { name: 'Fridge' }));
    await user.selectOptions(select('Location'), 'Fridge');
    await chooseType(user, 'Consumption');
    await user.selectOptions(select('Source'), 'Web');
    await user.click(within(table()).getByRole('button', { name: 'Amount' }));
    await pageBecomes(() => expect(lines()).toEqual(['2']));
    const expected = ['type=CONSUME', 'locationId=1', 'source=WEB'];
    expect(filtersOf(server, JOURNAL_PATH)).toEqual(expected);
    await pageBecomes(() => expect(filtersOf(server, TOTALS_PATH)).toEqual(expected));
    await user.click(exportButton());
    await pageBecomes(() => expect(downloads).toHaveLength(1));
    expect(filtersOf(server, EXPORT_PATH)).toEqual(expected);
    expect(new URL(server.requestsTo('GET', EXPORT_PATH)[0]?.url ?? '').searchParams.getAll('sort')).toEqual(['amount,asc', 'id,desc']);
  });

  it('FM-BK-18: a file that would be too large is refused with the reason of the server', async () => {
    const { user } = await renderJournal('/journal', { arrange: (state) => {
      state.maxExportRows = 3;
    } });
    await user.click(exportButton());
    await onPage(() => screen.queryByText(/more than 3 bookings/));
    expect(exportButton()).toHaveFocus();
    expect(downloads).toHaveLength(0);
  });

  it('W21.1: choices that cannot be loaded are named, the journal works without them, and they can be read again', async () => {
    let fails = true;
    const { user } = await renderJournal('/journal', { before: (server) => {
      for (const path of [USERS_PATH, LOCATIONS_PATH]) {
        const answer = server.handlerFor('GET', path);
        server.on('GET', path, (request) => (fails ? problem(500, 'INTERNAL_ERROR') : answer(request)));
      }
    } });
    expect(lines()).toEqual(EVERY_LINE);
    await onPage(() => screen.queryByText('These choices of the filters could not be loaded: Location, User.'));
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await onPage(() => screen.queryByRole('option', { name: 'Kim' }));
    await pageBecomes(() => expect(document.body).not.toHaveFocus());
  });
});

describe('the sums (W21.1, FM-BK-18)', () => {
  it('FM-BK-18: amounts per unit and values as the server gives them, and what has no price', async () => {
    await renderJournal();
    await pageBecomes(() => expect(sums()).toEqual({
      Receipts: '€1.19 | 1,000 ml', Consumption: '€0.24 | 300 ml | 1 row without a price is not in the value', Spoilage: 'none',
      'Corrections upwards': '€0.00 | 20 g | 1 row without a price is not in the value', 'Corrections downwards': 'none' }));
    expect(screen.getByText(/^Sums of all pages\./)).toBeInTheDocument();
  });

  it('FM-BK-18: two units and several rows without a price', async () => {
    await renderJournal('/journal', { arrange: ({ transactions }) => {
      Object.assign(transactions[2] ?? {}, { type: 'CONSUME' }); // 503: 250 g out, and a row of its own
      Object.assign(transactions[2]?.rows[1] ?? {}, { amount: -10 });
    } });
    await pageBecomes(() => expect(sums()['Consumption']).toBe('€0.24 | 260 g · 300 ml | 3 rows without a price are not in the value'));
  });

  it('FM-BK-18: the sums of another filter never stand beside the rows of this one', async () => {
    const held = holdAnswers('GET', TOTALS_PATH, ({ url }) => url.includes('source'));
    const { user } = await renderJournal('/journal', { before: held.before });
    await pageBecomes(() => expect(sums()).toHaveProperty('Receipts'));
    await user.selectOptions(select('Source'), 'API');
    await pageBecomes(() => expect(lines()).toEqual(['8']));
    expect(sums()).toEqual({});
    expect(screen.getByText('The sums are being calculated.')).toBeInTheDocument();
    held.open();
    await pageBecomes(() => expect(sums()['Receipts']).toBe('none'));
  });

  it('FM-BK-18: nor do new sums stand beside the rows of the filter before', async () => {
    const held = holdAnswers('GET', JOURNAL_PATH, ({ url }) => url.includes('source'));
    const { user, server } = await renderJournal('/journal', { before: held.before });
    await pageBecomes(() => expect(sums()).toHaveProperty('Receipts'));
    await user.selectOptions(select('Source'), 'API');
    await pageBecomes(() => expect(filtersOf(server, TOTALS_PATH)).toEqual(['source=API']));
    await new Promise((resolve) => { setTimeout(resolve); }); // the new sums have been read
    await new Promise((resolve) => { setTimeout(resolve); });
    expect(sums()).toEqual({});
    held.open();
    await pageBecomes(() => expect(sums()['Receipts']).toBe('none'));
  });

  it('FM-BK-18: after a change of the stock the sums of before never stand beside the new rows', async () => {
    let isHeld = false;
    const held = holdAnswers('GET', TOTALS_PATH, () => isHeld);
    const { state } = await renderJournal('/journal', { before: held.before });
    await pageBecomes(() => expect(sums()).toHaveProperty('Receipts'));
    isHeld = true;
    state.transactions.pop();
    stockChanged();
    await pageBecomes(() => expect(lines()[0]).toBe('11'));
    expect(sums()).toEqual({});
    held.open();
    await pageBecomes(() => expect(sums()['Consumption']).toBe('€0.24 | 200 ml'));
  });

  it('W21.1: sorting and turning the page do not calculate them again; a change of the stock does', async () => {
    const { user, server } = await renderJournal();
    await user.click(within(table()).getByRole('button', { name: 'Product' }));
    await pageBecomes(() => expect(lines()[0]).toBe('9'));
    expect(server.requestsTo('GET', TOTALS_PATH)).toHaveLength(1);
    stockChanged();
    await pageBecomes(() => expect(server.requestsTo('GET', TOTALS_PATH)).toHaveLength(2));
    await pageBecomes(() => expect(sums()).toHaveProperty('Receipts'));
  });

  it('W21.1: sums that cannot be loaded are said beside the rows; "try again" reads them and keeps the focus', async () => {
    let fails = true;
    const { user } = await renderJournal('/journal', { before: (server) => {
      const answer = server.handlerFor('GET', TOTALS_PATH);
      server.on('GET', TOTALS_PATH, (request) => (fails ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    expect(await onPage(() => screen.queryByText('The sums could not be loaded.'))).toHaveAttribute('role', 'alert');
    expect(lines()).toEqual(EVERY_LINE);
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await pageBecomes(() => expect(sums()).toHaveProperty('Receipts'));
    expect(document.body).not.toHaveFocus();
  });
});

describe('the rows of one booking (W21.3)', () => {
  it.each([['transfer', 3, 4], ['merge', 5, 6], ['state change', 10, 11]])(
    'W21.3: a %s unfolds its other row, without an action of its own', async (_name, first, second) => {
      const { user, server } = await renderJournal('/journal', { permissions: ['JOURNAL_READ', 'STOCK_REVERSE'] });
      const button = within(lineOf(first)).getByRole('button', { name: /^Other rows of the booking:/ });
      await user.click(button);
      await pageBecomes(() => expect(lines()).toContain(`${first}/${second}`));
      expect(lines().filter((line) => line.includes('/'))).toEqual([`${first}/${second}`]);
      expect(cellOf(`${first}/${second}`, 'Amount')).toBe(cellOf(second, 'Amount'));
      expect(within(lineOf(`${first}/${second}`)).queryAllByRole('button')).toEqual([]);
      expect(button).toHaveFocus();
      expect(server.requestsTo('GET', transactionPath(first === 3 ? 503 : first === 5 ? 504 : 508))).toHaveLength(1);
    });

  it('W21.3: a booking with one row does not unfold; the name of the button tells the rows apart', async () => {
    await renderJournal();
    expect(within(lineOf(1)).queryByRole('button', { name: /^Other rows/ })).toBeNull();
    expect(plain(within(lineOf(3)).getByRole('button', { name: /^Other rows/ }).getAttribute('aria-label')))
      .toMatch(/^Other rows of the booking: Transfer of Flour, 12\/24\/2026/);
  });
});

describe('the address and what is remembered (W21, Q-UX-2, W04.6)', () => {
  const remembered = (options: JournalPageOptions = {}): JournalPageOptions => ({ ...options, before: (server) => {
    server.views.set(VIEW, { version: 0, content: { filters: { source: 'API', reversals: 'hidden' }, columns: { user: false } } });
    options.before?.(server);
  } });

  it('Q-UX-2: filters and columns are as the user left them', async () => {
    const { user, server } = await renderJournal('/journal', remembered());
    expect(lines()).toEqual(['8']);
    expect(filtersOf(server, TOTALS_PATH)).toEqual(['source=API', 'reversed=false', 'reversal=false']);
    expect(within(table()).queryByRole('columnheader', { name: 'User' })).toBeNull();
    await user.selectOptions(select('Source'), 'Web');
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).toMatchObject({ filters: { source: 'WEB', reversals: 'hidden' } });
  });

  it('W04.6: the address presets product, location and types; the remembered filters wait for the next visit', async () => {
    const { user, server } = await renderJournal('/journal?productId=1&locationId=1&type=CONSUME&type=NONSENSE', remembered());
    expect(lines()).toEqual(['12', '2']);
    expect(filtersOf(server, JOURNAL_PATH)).toEqual(['type=CONSUME', 'productId=1', 'locationId=1']);
    await onPage(() => screen.queryByRole('button', { name: 'Remove filter “Milk”' }));
    await user.selectOptions(select('Source'), 'App');
    await pageBecomes(() => expect(lines()).toEqual(['12']));
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).toMatchObject({ filters: { source: 'API', reversals: 'hidden' } });
  });

  it.each(['productId=x', 'locationId=0', 'type=', 'transactionId=-1'])('W04.6: "%s" presets nothing', async (query) => {
    const { server } = await renderJournal(`/journal?${query}`, remembered());
    expect(filtersOf(server, JOURNAL_PATH)).toEqual(['source=API', 'reversed=false', 'reversal=false']);
  });

  it('FM-BK-4, FM-BK-18: the address of one booking shows it alone, by its number, whatever is remembered',
    async () => {
    const { user, server, router } = await renderJournal('/journal?transactionId=509', remembered());
    expect(lines()).toEqual(['12']);
    expect(lineOf(12)).toHaveClass('data-table__row--selected');
    expect(within(lineOf(12)).getByText('The booking you were looking for')).toBeInTheDocument(); // the mark in words
    expect(screen.getByText(/^The list shows only the booking you were looking for\./)).toBeInTheDocument();
    expect(filtersOf(server, JOURNAL_PATH)).toEqual(['transactionId=509']);
    expect(filtersOf(server, TOTALS_PATH)).toEqual(['transactionId=509']);
    expect(server.requestsTo('GET', transactionPath(509))).toEqual([]); // the list knows it
    await user.click(exportButton());
    await pageBecomes(() => expect(downloads).toHaveLength(1));
    expect(filtersOf(server, EXPORT_PATH)).toEqual(['transactionId=509']);
    expect(screen.queryByLabelText('From')).toBeNull();
    await user.click(screen.getByRole('link', { name: 'To the journal with your filters' }));
    await routeIs(router, ({ query }) => expect(query).toEqual({}));
    await pageBecomes(() => expect(lines()).toEqual(['8'])); // as remembered
    expect(screen.queryByText(/^The list shows only/)).toBeNull();
    await pageBecomes(() => expect(screen.getByRole('heading', { level: 1, name: 'Journal' })).toHaveFocus());
  });

  it('W04.6, Q-UX-2: another address of the journal shows its filters, one without any those of the user', async () => {
    const { user, server, router } = await renderJournal('/journal?productId=1', remembered());
    await onPage(() => screen.queryByRole('button', { name: 'Remove filter “Milk”' }));
    await user.selectOptions(select('Source'), 'App');
    await router.push('/journal?productId=2&type=CONSUME');
    await pageBecomes(() => expect(filtersOf(server, JOURNAL_PATH)).toEqual(['type=CONSUME', 'productId=2']));
    await pageBecomes(() => expect(filtersOf(server, TOTALS_PATH)).toEqual(['type=CONSUME', 'productId=2']));
    await router.push('/journal');
    await pageBecomes(() => expect(lines()).toEqual(['8'])); // as remembered
    expect(screen.queryByRole('button', { name: /^Remove filter/ })).toBeNull();
    expect(select('Source')).toHaveValue('API');
  });

  it('Q-UX-2, FM-BK-4: a change of the list beside one booking does not take the remembered period away', async () => {
    const filters = { period: { from: '2026-12-01', to: '' }, source: 'API' };
    const { user, server } = await renderJournal('/journal?transactionId=509', { before: (fake) => {
      fake.views.set(VIEW, { version: 0, content: { filters } });
    } });
    await user.click(within(table()).getByRole('button', { name: 'Product' }));
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).toEqual({ sort: 'product,asc', filters });
  });

  it('FM-BK-4: a booking that does not exist is said, and that the remembered filters apply', async () => {
    await renderJournal('/journal?transactionId=4711', remembered());
    expect(screen.getByText(/^This booking does not exist\. The list shows what your filters leave\./)).toBeInTheDocument();
    expect(screen.queryByText(/\bAll bookings\b/i)).toBeNull();
    expect(lines()).toEqual(['8']);
    expect(screen.queryByText('The booking you were looking for')).toBeNull();
  });

  it('FM-BK-18: a booking with more rows than a page: the list turns its pages, all of them of this booking',
    async () => {
    const { user, server } = await renderJournal('/journal?transactionId=503', { arrange: ({ transactions }) => {
      const { rows } = transactions[2] ?? { rows: [] };
      const [first] = rows;
      rows.splice(0, rows.length,
        ...Array.from({ length: 30 }, (_, index) => ({ ...first, id: 100 + index }) as typeof rows[number]));
    } });
    expect(lines()).toHaveLength(25);
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await pageBecomes(() => expect(lines()).toEqual(['104', '103', '102', '101', '100']));
    expect(filtersOf(server, JOURNAL_PATH)).toEqual(['transactionId=503']);
    expect(within(table()).getAllByText('The booking you were looking for')).toHaveLength(5);
  });

  it('FM-BK-4: a filter that hides the booking does not say that it does not exist', async () => {
    const { user } = await renderJournal('/journal?transactionId=509');
    await user.selectOptions(select('Source'), 'API');
    await pageBecomes(() => expect(lines()).toEqual([]));
    expect(screen.queryByText(/does not exist/)).toBeNull();
    expect(screen.getByText(/^The list shows only the booking you were looking for\./)).toBeInTheDocument();
  });

  it('FM-BK-4: a booking that cannot be loaded can be tried again', async () => {
    let fails = true;
    const page = renderJournal('/journal?transactionId=509', { before: (server) => {
      const answer = server.handlerFor('GET', JOURNAL_PATH);
      server.on('GET', JOURNAL_PATH, (request) => (fails ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    const again = await onPage(() => screen.queryByRole('button', { name: 'Try again' }));
    expect(screen.queryByText(/does not exist/)).toBeNull();
    fails = false;
    again.focus();
    again.click();
    await page;
    expect(lines()).toEqual(['12']);
    await pageBecomes(() => expect(document.body).not.toHaveFocus());
  });
});

describe('who sees what (Q-SEC-7)', () => {
  it('D63: with JOURNAL_READ alone the journal works; filters whose choices cannot be read are not offered and ask nothing', async () => {
    const { server } = await renderJournal('/journal', { permissions: ['JOURNAL_READ'] });
    expect(lines()).toEqual(EVERY_LINE);
    await pageBecomes(() => expect(sums()).toHaveProperty('Receipts'));
    await onPage(() => screen.queryByRole('option', { name: 'Kim' }));
    expect(screen.queryByText(/could not be loaded/)).toBeNull();
    expect([screen.queryByRole('combobox', { name: 'Location' }), screen.queryByRole('combobox', { name: 'Product' })]).toEqual([null, null]);
    expect(server.requestsTo('GET', LOCATIONS_PATH)).toHaveLength(0);
    expect(server.requestsTo('GET', PRODUCTS_PATH)).toHaveLength(0);
  });

  const recordRequests = ({ requests }: FakeServer): string[] => requests.map(({ url }) => new URL(url).pathname)
    .filter((path) => path.startsWith(PRODUCTS_PATH) || path.startsWith(LOCATIONS_PATH));

  it.each([
    ['product', 'productId', ['12', '2', '1'], '€0.24 | 300 ml | 1 row without a price is not in the value'],
    ['location', 'locationId', ['12', '11', '10', '4', '2', '1'], '€0.24 | 300 ml | 1 row without a price is not in the value'],
  ])('W04.6, D63: a %s that cannot be read still narrows the list, shown by its number, and can be removed', async (name, parameter, rows, eaten) => {
    const { user, server } = await renderJournal(`/journal?${parameter}=1`, { permissions: ['JOURNAL_READ'] });
    expect(lines()).toEqual(rows);
    expect(filtersOf(server, JOURNAL_PATH)).toEqual([`${parameter}=1`]);
    expect(filtersOf(server, TOTALS_PATH)).toEqual([`${parameter}=1`]);
    await pageBecomes(() => expect(sums()['Consumption']).toBe(eaten));
    const chosen = screen.getByRole('group', { name: name === 'product' ? 'Product' : 'Location' });
    expect(chosen).toHaveTextContent('No. 1');
    await user.click(within(chosen).getByRole('button', { name: 'Remove filter “No. 1”' }));
    await pageBecomes(() => expect(lines()).toEqual(EVERY_LINE));
    expect(chosen).not.toBeInTheDocument();
    await pageBecomes(() => expect(document.body).not.toHaveFocus());
    expect(recordRequests(server)).toEqual([]);
  });

  it('Q-UX-2, D63: product and location remembered from when they could be read apply and are shown', async () => {
    const { server } = await renderJournal('/journal', { permissions: ['JOURNAL_READ'], before: (fake) => {
      fake.views.set(VIEW, { version: 0, content: { filters: { product: '2', location: '1' } } });
    } });
    expect(lines()).toEqual(['11', '10', '4']);
    expect(filtersOf(server, JOURNAL_PATH)).toEqual(['productId=2', 'locationId=1']);
    expect(screen.getByRole('group', { name: 'Product' })).toHaveTextContent('No. 2');
    expect(screen.getByRole('group', { name: 'Location' })).toHaveTextContent('No. 1');
    expect(recordRequests(server)).toEqual([]);
  });

  it('D63: STOCK_READ beside JOURNAL_READ is enough to choose product and location', async () => {
    await renderJournal('/journal?productId=1', { permissions: ['JOURNAL_READ', 'STOCK_READ'] });
    await onPage(() => screen.queryByRole('button', { name: 'Remove filter “Milk”' }));
    await onPage(() => screen.queryByRole('option', { name: 'Fridge' }));
  });

  it('Q-SEC-7: with STOCK_READ alone the page is closed, although the server would answer', async () => {
    await openJournal('/journal', { permissions: ['STOCK_READ'] }); // no table comes: nothing may wait for one
    await onPage(() => screen.queryByText('You do not have the permission to open this page.'));
    expect(screen.queryByRole('table')).toBeNull();
  });
});
