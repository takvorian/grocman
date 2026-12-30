import { screen, within } from '@testing-library/vue';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { pageBecomes, onPage, routeIs } from '@/test/events';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { lastQuery, plain } from '@/test/pageActions';
import { heads, renderStock, rowOf, table } from '@/test/stock/stockPages';
import { GRAM, STOCK_PATH, stockedEntry } from '@/test/stock/stockServer';
import { downloadText } from '@/shared/list/csv';
import { flushViewSaves } from '@/shared/list/viewMemory';
import type { StockOverview } from '@/shared/stock/stockApi';

vi.mock('@/shared/list/csv', async (original) => ({ ...await original<object>(), downloadText: vi.fn() }));
beforeEach(() => void vi.mocked(downloadText).mockClear());

const VIEW = 'stock.overview';

/** The texts of the cells of a row, after the check box. */
const cells = (row: HTMLElement): string[] => [...row.querySelectorAll('th, td:not(.data-table__lead, .data-table__actions)')]
  .map((cell) => plain(cell.textContent).replace(/\s+/g, ' '));
const column = (row: HTMLElement, name: string): string => {
  const names = [...table().querySelectorAll('thead th:not(.data-table__lead)')].map((head) => plain(head.textContent));
  return cells(row)[names.indexOf(name)] ?? '';
};
const values = (server: FakeServer, name: string): string[] =>
  new URL(server.requestsTo('GET', STOCK_PATH).at(-1)?.url ?? '').searchParams.getAll(name);
const statusFilter = () => within(screen.getByRole('group', { name: 'Status' }));
const counters = (): string[] => statusFilter().getAllByRole('checkbox').map((box) => box.getAttribute('aria-label') ?? plain((box as HTMLInputElement).labels?.[0]?.textContent));
const sums = (): string[] => [...document.querySelectorAll('.stock-summary > div')]
  .map((sum) => [...sum.children].map((part) => plain(part.textContent)).join(' '));
const choose = (label: string, option: string) => ({ label, option });

describe('the rows (W03.2, FM-S-5)', () => {
  it('W03.2, FM-U-8: a line per product shows group, tags, amounts, places, dates, statuses and value as the server gives them', async () => {
    await renderStock();
    expect(heads()).toEqual(['Cheeseinactive', 'FlourBread', 'MilkFrozenOrganic', 'Stew']);
    const milk = rowOf('Milk');
    expect(column(milk, 'Amount')).toBe('1,500 ml (1.4 pack)'); // not the sum of 1 and 0.5 pack
    expect(column(milk, 'Location')).toBe('Fridge');
    expect(column(milk, 'Due date')).toBe('12/20/2026');
    expect(column(milk, 'Value')).toBe('€1.79');
    expect(within(milk).getByRole('list', { name: 'Tags' })).toHaveTextContent('Organic');
    expect(column(rowOf('Cheese'), 'Chill from')).toBe('12/26/2026');
  });

  it('FM-S-3, Q-UX-4: every status is a word, a minimum says what is missing, stock to throw away says so', async () => {
    await renderStock();
    const statuses = (name: string) => within(within(rowOf(name)).getByRole('list', { name: 'Status' })).getAllByRole('listitem')
      .map((item) => plain(item.textContent));
    expect(statuses('Milk')).toEqual(['Expired', 'Expiring soon', 'Opened', 'Below minimum stock', 'Throw away']);
    expect(column(rowOf('Milk'), 'Status')).toContain('Minimum 2,000 ml, missing 1,500 ml');
    expect(statuses('Cheese')).toEqual(['To chill']);
    expect(column(rowOf('Flour'), 'Status')).toBe('–');
  });

  it('D60 (a): stock of a child product that does not count towards the minimum is named', async () => {
    await renderStock({ arrange: (state) => {
      Object.assign(state.products[0]?.minimumStock ?? {}, { incomplete: true });
    } });
    expect(column(rowOf('Milk'), 'Status')).toContain('could not be converted and is not counted');
  });

  it('FM-ST-5: a product says how much of it is in a state', async () => {
    await renderStock();
    expect(column(rowOf('Flour'), 'Amount')).toBe('1,500 g of which 250 g cooked');
  });

  it('W03.2, D60 (h): the entries unfold below their product in the order of the server, with purchase and state', async () => {
    const { user } = await renderStock();
    await user.click(screen.getByRole('button', { name: 'Entries of Flour' }));
    await user.click(screen.getByRole('button', { name: 'Entries of Milk' }));
    expect(heads()).toEqual(['Cheeseinactive', 'FlourBread', 'FlourEntrycooked', 'FlourPurchased 12/01/2026',
      'MilkFrozenOrganic', 'MilkPurchased 12/14/2026 · ALDI', 'MilkPurchased 12/15/2026', 'Stew']);
    const expired = rowOf('MilkPurchased 12/14/2026');
    expect(column(expired, 'Amount')).toBe('1,000 ml (1 pack)');
    expect(column(expired, 'Status')).toBe('Expired Use byThrow away');
    expect(column(expired, 'Value')).toBe('€1.19');
    // chilled already (FM-CH-3); no due date (D35); worth what the server says without a price of its own
    expect(column(rowOf('FlourEntry'), 'Chill from')).toBe('chilled');
    expect(column(rowOf('FlourPurchased'), 'Due date')).toBe('–');
    expect(column(rowOf('FlourPurchased'), 'Value')).toBe('€1.10');
  });

  it('W03.2: without grouping a line is one entry, asked of the server and remembered', async () => {
    const { user, server } = await renderStock();
    expect(lastQuery(server, STOCK_PATH)).toMatchObject({ grouped: 'true', sort: 'product,asc' });
    await user.click(screen.getByRole('radio', { name: 'Single entries' }));
    await pageBecomes(() => expect(heads()).toHaveLength(7));
    expect(lastQuery(server, STOCK_PATH).grouped).toBe('false');
    expect(heads().filter((head) => head.startsWith('Milk'))).toEqual(
      ['MilkFrozenOrganicPurchased 12/14/2026 · ALDI', 'MilkFrozenOrganicPurchased 12/15/2026']);
    expect(screen.queryByRole('button', { name: /^Entries of/ })).toBeNull();
    expect(sums()).toEqual(['Products 4', 'Stock entries 7', 'Value €12.64']);
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).toMatchObject({ arrangement: 'entries' });
  });

  it('FM-CK-9: a dish is listed like food', async () => {
    await renderStock();
    expect(cells(rowOf('Stew'))).toEqual(['Stew', '2 pcs', 'Freezer', '06/01/2027', '–', '–', '€4.50']);
  });

  it('W03.2: the columns sort by the server, and a 400 on a remembered order falls back to the default', async () => {
    const { user, server } = await renderStock({ before: (fake) => {
      const original = fake.handlerFor('GET', STOCK_PATH);
      fake.on('GET', STOCK_PATH, (request) => original(request.url.includes('sort=value')
        ? new Request(request.url.replace('sort=value', 'sort=gone'), request) : request));
      fake.views.set(VIEW, { version: 0, content: { sort: { field: 'value', direction: 'desc' } } });
    } });
    await pageBecomes(() => expect(lastQuery(server, STOCK_PATH).sort).toBe('product,asc'));
    await user.click(screen.getByRole('button', { name: 'Due date' }));
    await pageBecomes(() => expect(heads()[0]).toBe('MilkFrozenOrganic'));
    await user.click(screen.getByRole('button', { name: 'Amount' }));
    await pageBecomes(() => expect(heads()[0]).toBe('Stew'));
  });

  it('W03.2: the name leads to the product only for who may open it', async () => {
    const { user, router, view } = await renderStock();
    await user.click(screen.getByRole('link', { name: 'Milk' }));
    await routeIs(router, (route) => expect(route.path).toBe('/products/1'));
    view.unmount();
    await renderStock({ permissions: ['STOCK_READ'] });
    expect(within(table()).queryByRole('link')).toBeNull();
    expect(within(table()).queryByText('Actions')).toBeNull(); // nothing to do: no column for it
  });

  it('W03.2, Q-I18N-3: amounts, dates and names are German for a German user', async () => {
    const { user } = await renderStock({ german: true });
    await user.click(screen.getByRole('button', { name: 'Einträge von Milk' }));
    const row = rowOf('MilkGekauft 14.12.2026');
    expect(cells(row)).toEqual(['MilkGekauft 14.12.2026 · ALDI', '1.000 ml (1 pack)', 'Fridge', '20.12.2026', '–',
      'Abgelaufen VerbrauchsdatumEntsorgen', '1,19 €']);
    expect(within(row).getByRole('checkbox', { name: (name) =>
      plain(name) === 'Milk, 1.000 ml, Fridge, gekauft 14.12.2026, ALDI, fällig 20.12.2026 markieren' })).toBeInTheDocument();
    expect(cells(rowOf('MilkFrozen'))[5]).toContain('Minimum 2.000 ml, es fehlen 1.500 ml');
    expect(screen.getByRole('checkbox', { name: 'Abgelaufen (1)' })).toBeInTheDocument();
    expect(cells(rowOf('Flour'))[1]).toBe('1.500 g davon 250 g cooked');
  });
});

describe('the filters (W03.1, FM-S-5)', () => {
  it('W03.1: the search finds a product by its name or its barcode', async () => {
    const { user, server } = await renderStock();
    const search = screen.getByRole('searchbox', { name: 'Name or barcode' });
    await user.type(search, 'chee');
    await pageBecomes(() => expect(heads()).toEqual(['Cheeseinactive']));
    await user.clear(search);
    await user.type(search, '4001234567893');
    await pageBecomes(() => expect(heads()).toEqual(['MilkFrozenOrganic']));
    expect(lastQuery(server, STOCK_PATH).q).toBe('4001234567893');
  });

  it.each([
    { ...choose('Location', 'Pantry'), query: { locationId: '3' }, found: ['Cheeseinactive', 'FlourBread'] },
    { ...choose('Location type', 'Freezer'), query: { locationType: 'FREEZER' }, found: ['Stew'] },
    { ...choose('Product group', 'Bread'), query: { productGroupId: '2' }, found: ['FlourBread'] },
    { ...choose('Store', 'ALDI'), query: { storeId: '1' }, found: ['MilkFrozenOrganic'] },
  ])('W03.1: "$label" is a filter of the server', async ({ label, option, query, found }) => {
    const { user, server } = await renderStock();
    await user.selectOptions(screen.getByRole('combobox', { name: label }), option);
    await pageBecomes(() => expect(heads()).toEqual(found));
    expect(lastQuery(server, STOCK_PATH)).toMatchObject(query);
  });

  it('FM-S-5: a line that shows only a part of a product says how much there is in all', async () => {
    const { user } = await renderStock();
    await user.selectOptions(screen.getByRole('combobox', { name: 'Location' }), 'Pantry');
    await pageBecomes(() => expect(column(rowOf('Flour'), 'Amount')).toBe('1,250 g of 1,500 g in all'));
  });

  it('W03.1, D60 (c), (e): several states mean any of them, "without state" is one of them', async () => {
    const { user, server } = await renderStock();
    await user.click(screen.getByText(/^State: /, { selector: 'summary' }));
    await user.click(await onPage(() => screen.queryByRole('checkbox', { name: 'cooked' })));
    await pageBecomes(() => expect(heads()).toEqual(['FlourBread']));
    expect([values(server, 'stateId'), values(server, 'withoutState')]).toEqual([['1'], []]);
    await user.click(screen.getByRole('checkbox', { name: 'Without state' }));
    await pageBecomes(() => expect(heads()).toHaveLength(4));
    expect([values(server, 'stateId'), values(server, 'withoutState')]).toEqual([['1'], ['true']]);
  });

  it('W03.1, FM-K-4: the tags are those of the products', async () => {
    const { user, server } = await renderStock();
    await user.click(screen.getByText(/^Tags: /, { selector: 'summary' }));
    await user.click(await onPage(() => screen.queryByRole('checkbox', { name: 'Organic' })));
    await pageBecomes(() => expect(heads()).toEqual(['MilkFrozenOrganic']));
    expect(values(server, 'keyId')).toEqual(['81']);
  });

  it('W03.1, D60 (e), (g): several statuses mean any of them; the counters follow the other filters, not the status', async () => {
    const { user, server } = await renderStock();
    const all = ['Expired (1)', 'Expiring soon (1)', 'To chill (1)', 'Opened (1)', 'Below minimum stock (1)', 'Out of stock (1)'];
    expect(counters()).toEqual(all);
    await user.click(statusFilter().getByRole('checkbox', { name: 'Expired (1)' }));
    await user.click(statusFilter().getByRole('checkbox', { name: 'To chill (1)' }));
    await pageBecomes(() => expect(heads()).toEqual(['Cheeseinactive', 'MilkFrozenOrganic']));
    expect(values(server, 'status')).toEqual(['EXPIRED', 'TO_CHILL']);
    expect(counters()).toEqual(all);
    await user.selectOptions(screen.getByRole('combobox', { name: 'Location' }), 'Fridge');
    await pageBecomes(() => expect(counters()).toEqual(['Expired (1)', 'Expiring soon (1)', 'To chill (0)', 'Opened (1)',
      'Below minimum stock (1)', 'Out of stock (0)']));
  });

  it('W03.5: a product without stock appears only with the filter of its status', async () => {
    const { user } = await renderStock();
    expect(heads()).not.toContain('Salt');
    await user.click(statusFilter().getByRole('checkbox', { name: 'Out of stock (1)' }));
    await pageBecomes(() => expect(heads()).toEqual(['Salt']));
    expect(cells(rowOf('Salt'))).toEqual(['Salt', '0 g', '–', '–', '–', 'Out of stock', '€0.00']);
    await user.click(screen.getByRole('radio', { name: 'Single entries' }));
    await pageBecomes(() => expect(screen.getByRole('radio', { name: 'Single entries' })).toBeChecked());
    expect(heads()).toEqual(['Salt']);
  });

  it('W03.1: filters are remembered, also a state, whose names arrive later', async () => {
    const { server } = await renderStock({ before: (fake) => void fake.views.set(VIEW, { version: 0,
      content: { filters: { state: ['1', 'none'], status: ['EXPIRED'] } } }) });
    await pageBecomes(() => expect(heads()).toEqual(['MilkFrozenOrganic']));
    expect([values(server, 'stateId'), values(server, 'withoutState'), values(server, 'status')])
      .toEqual([['1'], ['true'], ['EXPIRED']]);
  });

  it('W03.1, D63: STOCK_READ alone is enough for every filter and its choices', async () => {
    const { notices } = await renderStock({ permissions: ['STOCK_READ'] });
    const options = (name: string) => within(screen.getByRole('combobox', { name })).getAllByRole('option').length;
    await pageBecomes(() => expect(['Location', 'Product group', 'Store'].map(options).every((count) => count > 1)).toBe(true));
    await onPage(() => screen.queryByRole('checkbox', { name: 'cooked', hidden: true }));
    expect(screen.queryByText(/could not be loaded/)).toBeNull();
    expect(notices.notices).toEqual([]);
  });

  it('W03.1: "without state" is there although the states cannot be loaded, and a remembered state is kept', async () => {
    const { user, server } = await renderStock({ before: (fake) => {
      fake.on('GET', '/api/v1/states', () => new Response(null, { status: 500 }));
      fake.views.set(VIEW, { version: 0, content: { filters: { state: ['1'] } } });
    } });
    expect(await screen.findByText('These choices of the filters could not be loaded: State.')).toBeInTheDocument();
    expect(values(server, 'stateId')).toEqual(['1']);
    await user.click(screen.getByText(/^State: /, { selector: 'summary' }));
    await user.click(screen.getByRole('checkbox', { name: 'Without state' }));
    await pageBecomes(() => expect(values(server, 'withoutState')).toEqual(['true']));
    expect(values(server, 'stateId')).toEqual(['1']);
    await user.click(screen.getByRole('checkbox', { name: 'Without state' }));
    await pageBecomes(() => expect(values(server, 'withoutState')).toEqual([]));
    expect(values(server, 'stateId')).toEqual(['1']);
  });

  it('W03.1: choices that could not be loaded are named once, with "try again"', async () => {
    let fails = true;
    const { user } = await renderStock({ before: (fake) => {
      const original = fake.handlerFor('GET', '/api/v1/stores');
      fake.on('GET', '/api/v1/stores', (request) => (fails ? new Response(null, { status: 500 }) : original(request)));
    } });
    expect(await screen.findByText('These choices of the filters could not be loaded: Store.')).toBeInTheDocument();
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await pageBecomes(() => expect(within(screen.getByRole('combobox', { name: 'Store' })).getAllByRole('option')).toHaveLength(5));
    expect(document.body).not.toHaveFocus();
  });
});

describe('the sums (W03.6)', () => {
  it('W03.6, FM-S-5: the footer shows the sums of the server for everything the filters leave, not of the page', async () => {
    const { user } = await renderStock({ arrange: (state) => {
      const MANY = { id: 30, name: 'Rice' };
      state.products.push(...Array.from({ length: 60 }, (_, index) => ({ product: { ...MANY, id: 30 + index }, kind: 'FOOD' as const,
        tags: [], active: true, barcodes: [], unit: GRAM, statuses: [],
        entries: [stockedEntry(300 + index, { ...MANY, id: 30 + index }, 'Pantry', { amount: 1, unit: GRAM }, { value: 1 })] })));
    } });
    expect(sums()).toEqual(['Products 64', 'Stock entries 67', 'Value €72.64']);
    expect(heads()).toHaveLength(25);
    await user.click(screen.getByRole('button', { name: 'Last page' }));
    await pageBecomes(() => expect(heads()).toHaveLength(14));
    expect(sums()).toEqual(['Products 64', 'Stock entries 67', 'Value €72.64']);
    await user.selectOptions(screen.getByRole('combobox', { name: 'Product group' }), 'Bread');
    await pageBecomes(() => expect(sums()).toEqual(['Products 1', 'Stock entries 2', 'Value €1.35']));
  });

  it('W03.6, FM-PR-5: in words how far the value is known, and nothing where every entry has a price', async () => {
    const { user } = await renderStock({ arrange: ({ products }) => {
      const [milk, , cheese] = products;
      cheese?.entries.forEach(({ entry }) => delete entry.value);
      delete milk?.entries[0]?.entry.value;
    } });
    expect(screen.getByText('1 entry has no price of its own and counts with the last known price of its product.'))
      .toBeInTheDocument();
    expect(screen.getByText('For 3 entries no price is known; they are not in the value.')).toBeInTheDocument();
    await user.selectOptions(screen.getByRole('combobox', { name: 'Location' }), 'Freezer');
    await pageBecomes(() => expect(sums()).toEqual(['Products 1', 'Stock entries 1', 'Value €4.50']));
    expect(screen.queryByText(/price of its own|no price is known/)).toBeNull();
  });

  it('W03.6: while the list cannot be shown there are no sums, no marks and nothing to do with them', async () => {
    let fails = false;
    const { user } = await renderStock({ before: (fake) => {
      const original = fake.handlerFor('GET', STOCK_PATH);
      fake.on('GET', STOCK_PATH, (request) => (fails ? new Response(null, { status: 500 }) : original(request)));
    } });
    await user.click(screen.getByRole('checkbox', { name: 'Mark Milk' }));
    expect(screen.getByRole('button', { name: 'Print labels' })).toBeInTheDocument();
    fails = true;
    await user.click(screen.getByRole('button', { name: 'Value' }));
    await pageBecomes(() => expect(screen.getByText('Marked: 0')).toBeInTheDocument());
    expect(screen.queryByRole('button', { name: 'Print labels' })).toBeNull();
    expect(screen.getByRole('checkbox', { name: 'Mark all entries of this page' })).toBeDisabled();
    expect(sums()).toEqual([]);
  });

  it('W03.6: an answer the list no longer waits for replaces neither counters nor sums', async () => {
    let end: () => void = () => undefined;
    const { user } = await renderStock({ before: (fake) => {
      const original = fake.handlerFor('GET', STOCK_PATH);
      // the head of the answer is there at once, its content only after the list has gone on
      fake.on('GET', STOCK_PATH, (request) => (!request.url.includes('locationId=2') ? original(request)
        : new Response(new ReadableStream({ async start(body) {
          const content = await (original(request) as Response).text();
          end = () => {
            body.enqueue(new TextEncoder().encode(content));
            body.close();
          };
        } }), { headers: { 'Content-Type': 'application/json' } })));
    } });
    const location = screen.getByRole('combobox', { name: 'Location' });
    await user.selectOptions(location, 'Freezer');
    await user.selectOptions(location, 'Pantry');
    const pantry = ['Products 2', 'Stock entries 2', 'Value €3.10'];
    await pageBecomes(() => expect(sums()).toEqual(pantry));
    end();
    await new Promise((resolve) => { setTimeout(resolve, 20); });
    expect(sums()).toEqual(pantry);
  });

  it('W03.6: the pager says what it counts, products or stock entries', async () => {
    const { user } = await renderStock();
    const said = (text: string) => screen.queryAllByText(text).map((place) => place.closest('[aria-live]') !== null).sort();
    await pageBecomes(() => expect(said('Products: 4')).toEqual([false, true])); // the pager, and for screen readers
    await user.click(screen.getByRole('radio', { name: 'Single entries' }));
    await pageBecomes(() => expect(said('Entries: 7')).toEqual([false, true]));
    expect(screen.queryByText(/^Products: /)).toBeNull();
  });
});

describe('the export (W00.6, W03)', () => {
  const download = () => vi.mocked(downloadText);

  it('W00.6: single entries can be told apart: state, store, day of purchase, and "chilled" where the table says so', async () => {
    const { user } = await renderStock({ before: (fake) => void fake.views.set(VIEW, { version: 0, content: {
      arrangement: 'entries', columns: { state: true, store: true, purchasedOn: true } } }) });
    await pageBecomes(() => expect(heads()).toHaveLength(7));
    expect(column(rowOf('FlourBreadEntry'), 'State')).toBe('cooked');
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    await vi.waitFor(() => expect(download()).toHaveBeenCalled());
    const rows = plain(download().mock.calls[0]?.[1]).split('\r\n');
    expect(rows[0]).toContain('Product,Amount,State,Location,Due date,Chill from,Store,Purchased on,Status,Value');
    expect(rows).toContain('Flour,250 g,cooked,Fridge,2027-01-02,chilled,,,,0.25');
    expect(rows.find((row) => row.startsWith('Milk,"1,000 ml'))).toContain('Fridge,2026-12-20,,ALDI,2026-12-14,"Expired, Below minimum stock",1.19');
  });

  it('W03.6: the pages of an export replace neither counters nor sums', async () => {
    const { user } = await renderStock({ before: (fake) => {
      const original = fake.handlerFor('GET', STOCK_PATH);
      let answers = 0;
      fake.on('GET', STOCK_PATH, async (request) => {
        const answer = await (original(request) as Response).json() as StockOverview;
        answers += 1;
        return jsonResponse({ ...answer, totals: { ...answer.totals, products: 100 * answers } });
      });
    } });
    expect(sums()[0]).toBe('Products 100');
    await user.click(screen.getByRole('button', { name: 'Export CSV' }));
    await vi.waitFor(() => expect(download()).toHaveBeenCalled());
    expect(sums()[0]).toBe('Products 100');
  });
});

describe('opened with filters of a link (W02.1, Q-UX-2)', () => {
  const NOTE = /^A link has opened this list with filters of its own/;

  it('W02.1, Q-UX-2: says so, remembers no filter, and leads back to the own ones, with the focus kept', async () => {
    const { server, user, router } = await renderStock({ arrange: (_state, server) => {
      server.views.set(VIEW, { version: 1, content: { filters: { locationType: 'NORMAL' } } });
    } });
    expect(screen.queryByText(NOTE)).toBeNull();
    await router.push({ name: 'stock', query: { status: 'EXPIRED', search: 'Milk' } });
    expect(await onPage(() => screen.queryByText(NOTE))).toBeInTheDocument();
    await pageBecomes(() => expect(lastQuery(server, STOCK_PATH)).toMatchObject({ status: 'EXPIRED', q: 'Milk' }));
    expect(lastQuery(server, STOCK_PATH)).not.toHaveProperty('locationType');
    await user.click(statusFilter().getByRole('checkbox', { name: /^Expired/ }));
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).toMatchObject({ filters: { locationType: 'NORMAL' } });
    await user.click(screen.getByRole('button', { name: 'Show with my filters' }));
    await routeIs(router, (route) => expect(route.fullPath).toBe('/stock'));
    await pageBecomes(() => expect(lastQuery(server, STOCK_PATH)).toMatchObject({ locationType: 'NORMAL' }));
    expect(screen.queryByText(NOTE)).toBeNull();
    expect(document.activeElement).not.toBe(document.body);
  });

  it('W02.1: another page with an address of its own is no filter of the list that is being left', async () => {
    const { server, router } = await renderStock();
    await router.push({ name: 'stock', query: { status: 'EXPIRED' } });
    await pageBecomes(() => expect(lastQuery(server, STOCK_PATH)).toMatchObject({ status: 'EXPIRED' }));
    const before = server.requestsTo('GET', STOCK_PATH).length;
    await router.push({ name: 'products', query: { status: 'TO_CHILL' } });
    await routeIs(router, (route) => expect(route.name).toBe('products'));
    expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(before);
  });
});
