import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { useUp } from '@/test/booking/bookingServer';
import { confirmation, openedDialog } from '@/test/booking/bookingPages';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { problem } from '@/test/masterData/masterDataServer';
import { plain } from '@/test/pageActions';
import { renderStocked, STOCK_READER, type StockedPageOptions } from '@/test/products/stockedProductPages';
import { buttonsOf, heads, named, rowOf, table } from '@/test/stock/stockPages';
import { STOCK_PATH } from '@/test/stock/stockServer';

/** W04.6, W03, D73: the stock of one product on its page, from the same list as the stock page. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-28T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

const tabs = (): string[] => screen.getAllByRole('tab').map((tab) => plain(tab.textContent));
const tabOf = (name: string): string | undefined => tabs().find((label) => label.startsWith(name));
const lastStock = (server: { requestsTo(method: string, path: string): Request[] }) =>
  Object.fromEntries(new URL(server.requestsTo('GET', STOCK_PATH).at(-1)?.url ?? '').searchParams);

async function openStock(id: number, name: string, options: StockedPageOptions = {}) {
  const app = await renderStocked(`${id}?tab=stock`, name, options);
  await onPage(() => screen.queryByText(options.german === true ? 'Warenwert' : 'Value', { selector: 'dt' }));
  return app;
}

describe('the tab "stock" of a product (W04.6, W03)', () => {
  it('W04.6: only the entries of the product, by due date, with their actions, their sums and no column that says the same twice', async () => {
    const { server } = await openStock(1, 'Milk');
    expect(heads()).toEqual(['MilkPurchased 12/14/2026 · ALDI', 'MilkPurchased 12/15/2026']);
    expect(lastStock(server)).toMatchObject({ productId: '1', grouped: 'false', sort: 'dueDate,asc' });
    expect(within(table()).getAllByRole('columnheader').map((head) => plain(head.textContent)))
      .toEqual(expect.arrayContaining(['Entry', 'Amount', 'Location', 'Due date', 'Status', 'Value']));
    expect(within(table()).queryByRole('columnheader', { name: 'Product' })).toBeNull();
    expect(buttonsOf(rowOf('MilkPurchased 12/14/2026'))).toEqual(expect.arrayContaining(
      [expect.stringMatching(/^Consume: Milk/), expect.stringMatching(/^Move: Milk/), expect.stringMatching(/^Actions for Milk/)]));
    const summary = [...document.querySelectorAll('.stock-summary > div')].map((part) => plain(part.textContent));
    expect(summary).toEqual(['Stock entries2', 'Value€1.79']);
  });

  it('W04.6: what tells no entry of one product apart is no filter; a filter is not remembered', async () => {
    const { server, user } = await openStock(1, 'Milk');
    expect(screen.queryByRole('searchbox')).toBeNull();
    expect(screen.queryByRole('combobox', { name: 'Product group' })).toBeNull();
    expect(screen.queryByRole('checkbox', { name: /^Below/ })).toBeNull();
    await onPage(() => screen.queryByRole('option', { name: 'Fridge' }));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Location' }), 'Pantry');
    await pageBecomes(() => expect(lastStock(server)).toMatchObject({ locationId: '3', productId: '1' }));
    expect(tabOf('Stock')).toBe('Stock (2)');
    const views = server.requests.filter(({ method, url }) => method === 'PUT' && url.includes('/me/views/'));
    expect(views.map(({ url }) => url)).not.toContainEqual(expect.stringContaining('stock.overview'));
  });

  it('W04.1, W04.6: a booking made in the tab is seen at once in the list, the numbers and the journal, and so is undoing it', async () => {
    const { user } = await openStock(1, 'Milk');
    expect([tabOf('Stock'), tabOf('Journal')]).toEqual(['Stock (2)', 'Journal (3)']);
    await user.click(screen.getByRole('button', { name: named('Consume: Milk, 500 ml, Fridge, Opened, purchased 12/15/2026, due 12/29/2026') }));
    const dialog = await openedDialog('Consume');
    await user.click(await within(dialog).findByRole('button', { name: named('Everything (500 ml)') }));
    await user.click(within(dialog).getByRole('button', { name: 'Consume' }));
    const notice = await confirmation('Milk');
    await pageBecomes(() => expect(heads()).toEqual(['MilkPurchased 12/14/2026 · ALDI']));
    await pageBecomes(() => expect([tabOf('Stock'), tabOf('Journal')]).toEqual(['Stock (1)', 'Journal (4)']));
    await user.click(within(notice).getByRole('button', { name: /^Undo/ }));
    await pageBecomes(() => expect(heads()).toHaveLength(2));
    await pageBecomes(() => expect([tabOf('Stock'), tabOf('Journal')]).toEqual(['Stock (2)', 'Journal (5)']));
  });

  it('W03.4: a purchase and a consumption of the product are opened beside the heading, with the product given', async () => {
    const { user } = await openStock(2, 'Flour');
    await user.click(screen.getByRole('button', { name: 'Consume' }));
    expect(await within(await openedDialog('Consume')).findByText('Flour', { selector: 'strong' })).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await onPage(() => (screen.queryByRole('dialog') === null ? document.body : null));
    await user.click(screen.getByRole('button', { name: 'Book stock' }));
    expect(await within(await openedDialog('Purchase')).findByText('Flour', { selector: 'strong' })).toBeInTheDocument();
  });

  it('W04.6, Q-SEC-7: a reader sees the stock without any booking', async () => {
    await openStock(1, 'Milk', { permissions: STOCK_READER });
    expect(within(rowOf('MilkPurchased 12/14/2026')).queryAllByRole('button')).toEqual([]);
    expect(screen.queryByRole('button', { name: 'Book stock' })).toBeNull();
  });

  it('W04.6: a product without stock says so, and its number is 0', async () => {
    await openStock(5, 'Salt');
    expect(screen.getByText('There are no entries yet.')).toBeInTheDocument();
    expect(tabOf('Stock')).toBe('Stock (0)');
    expect(screen.queryByRole('button', { name: 'Consume' })).toBeNull();
  });

  it('D73, FM-P-2: the stock of child products is not included, which is said, and led to', async () => {
    const { router, user } = await openStock(3, 'Cheese');
    expect(screen.getByText(/not that of its child products/)).toBeInTheDocument();
    const child = await onPage(() => screen.queryByRole('link', { name: 'Gouda' }));
    await user.click(child);
    await routeIs(router, (route) => expect(route.fullPath).toBe('/products/4?tab=stock'));
    expect(await onPage(() => screen.queryByRole('link', { name: 'Cheese' }))).toHaveAttribute('href', '/products/3?tab=stock');
  });

  it('D73: child products that cannot be read are said, and can be tried again', async () => {
    let isDown = true;
    const { user } = await openStock(3, 'Cheese', { arrange: (_state, server) => {
      const list = server.handlerFor('GET', '/api/v1/products');
      server.on('GET', '/api/v1/products', (request) => (isDown && request.url.includes('parentProductId') ? problem(503, 'INTERNAL_ERROR')
        : list(request)));
    } });
    await onPage(() => screen.queryByText('The child products could not be loaded.'));
    isDown = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await onPage(() => screen.queryByRole('link', { name: 'Gouda' }))).toBeInTheDocument();
  });

  it('W04.6: German', async () => {
    await openStock(1, 'Milk', { german: true });
    expect(heads()).toEqual(['MilkGekauft 14.12.2026 · ALDI', 'MilkGekauft 15.12.2026']);
    expect(tabOf('Bestand')).toBe('Bestand (2)');
  });
});

describe('the numbers in the tabs (W04.1)', () => {
  it('W04.1: the entries in stock are not known before the tab has shown them; the bookings are', async () => {
    const { user } = await renderStocked('1', 'Milk');
    await pageBecomes(() => expect([tabOf('Stock'), tabOf('Journal')]).toEqual(['Stock', 'Journal (3)']));
    await user.click(screen.getByRole('tab', { name: 'Stock' }));
    await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (2)'));
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    expect(tabOf('Stock')).toBe('Stock (2)');
  });

  it('W04.1: used-up entries do not count as stock', async () => {
    await openStock(1, 'Milk', { arrange: (state) => useUp(state, 102) });
    expect(tabOf('Stock')).toBe('Stock (1)');
  });

  it('Q-SEC-7: without the right to read stock or journal neither tab is there, and its address shows the master data', async () => {
    const { server } = await renderStocked('1?tab=stock', 'Milk', { permissions: ['MASTERDATA_READ'] });
    expect([tabOf('Stock'), tabOf('Journal')]).toEqual([undefined, undefined]);
    expect(screen.getByRole('tab', { selected: true })).toHaveTextContent('Master data');
    expect(server.requests.filter(({ url }) => /\/stock/.test(url))).toEqual([]);
  });

  it('Q-SEC-7: with JOURNAL_READ only the journal is there', async () => {
    await renderStocked('1', 'Milk', { permissions: ['MASTERDATA_READ', 'JOURNAL_READ'] });
    expect([tabOf('Stock'), tabOf('Journal')]).toEqual([undefined, 'Journal (3)']);
  });

});
