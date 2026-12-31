import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { compileStyle } from 'vue/compiler-sfc';
import { FEATURES } from '@/app/features/registry';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { chooseFrom } from '@/test/pageActions';
import { flushViewSaves } from './viewMemory';
import { LAYER } from '@/shared/ui';
import { demoFeature } from '@/test/demo/demoFeature';
import { DEMO_PATH, demoItem, IN_USE_NAME, installDemoServer, type DemoItem } from '@/test/demo/demoServer';
import type { ViewStateResponse } from '@/api';
import { jsonResponse, problemResponse, testUser, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { readSource } from '@/test/sources';

const VIEW_PATH = '/api/v1/me/views/demo.items';
const WAIT = { timeout: 4000 };

function manyItems(count = 60): DemoItem[] {
  return Array.from({ length: count }, (_, index) => demoItem(index + 1));
}

/**
 * A user whose steps never wait for a timer (`delay: null`): the debounce of the search (300 ms) and of the
 * remembered view (1 s) cannot run out between two steps, however slow the machine is.
 */
function steadyUser() {
  return userEvent.setup({ delay: null });
}

async function renderDemo(items: DemoItem[] = manyItems(), options: AppOptions = {}) {
  const app = await renderApp('/demo', {
    user: testUser(), features: [...FEATURES, demoFeature], ...options,
    before: (server) => {
      installDemoServer(server, items);
      options.before?.(server);
    },
  });
  await onPage(() => screen.queryByRole('table'));
  await pageBecomes(() => expect(screen.queryByText(/^(Loading entries|Einträge werden geladen)/)).toBeNull());
  return { ...app, user: userEvent.setup() };
}

/** The z-index of the layer an element lies in (its own or that of the nearest ancestor that sets one inline). */
function layerOf(element: Element): number {
  for (let current: Element | null = element; current !== null; current = current.parentElement) {
    const value = (current as HTMLElement).style.zIndex;
    if (value !== '') {
      return Number(value);
    }
  }
  return 0;
}

/** The query of the n-th request (0-based; -1 = the last) of the list. */
function listQuery(server: FakeServer, index = -1): URLSearchParams {
  const requests = server.requestsTo('GET', DEMO_PATH);
  const request = requests.at(index);
  if (request === undefined) {
    throw new Error('no list request');
  }
  return new URL(request.url).searchParams;
}

function rowNames(): string[] {
  const table = screen.getByRole('table', { name: 'Demo items' });
  return within(table).getAllByRole('rowheader').map((cell) => cell.textContent.trim());
}

/** An end of the "Best before" date range filter (the quantity range has "From" and "To" too). */
function bestBefore(end: 'From' | 'To'): HTMLElement {
  return within(screen.getByRole('group', { name: 'Best before' })).getByLabelText(end);
}

/** The tests load no styles: the rules of the filters themselves, compiled for their scope as the build does. */
function loadFilterStyles(): HTMLStyleElement {
  const scope = [...document.querySelector('.list-filters')?.attributes ?? []].map(({ name }) => name)
    .find((name) => name.startsWith('data-v-')) as string;
  const css = /<style scoped>([^]*)<\/style>/.exec(readSource('shared/list/ListFilters.vue'))?.[1] ?? '';
  const style = document.createElement('style');
  style.textContent = compileStyle({ source: css, filename: 'ListFilters.vue', id: scope, scoped: true }).code;
  document.head.append(style);
  return style;
}

function columnHeads(): string[] {
  // the last head names the row actions (tested on its own)
  return screen.getAllByRole('columnheader').map((head) => head.textContent.trim()).filter((head) => head !== 'Actions');
}

/** Chooses an entry of a row's menu, which has then left the page: the next menu can hold entries of the same names. */
async function chooseRowAction(user: ReturnType<typeof userEvent.setup>, row: string, entry: string): Promise<void> {
  await chooseFrom(user, screen.getByRole('button', { name: `Actions for ${row}` }), entry);
}

afterEach(() => {
  vi.useRealTimers();
});

describe('list building block (W00.6, Q-UX-2)', () => {
  it('W00.6: loads the first page sorted by the default order, with formatted cells and the entry count', async () => {
    const { server } = await renderDemo();
    const query = listQuery(server);
    expect(Object.fromEntries(query)).toEqual({ page: '0', size: '25', sort: 'name,asc' });
    expect(rowNames()).toHaveLength(25);
    expect(rowNames()[0]).toBe('Item 01');
    expect(columnHeads()).toEqual(['Name', 'Category', 'Quantity', 'Price', 'Best before', 'Active']);
    const firstRow = screen.getAllByRole('row')[1] as HTMLElement;
    expect(within(firstRow).getAllByRole('cell').map((cell) => cell.textContent.trim()))
      .toEqual(['Fruit', '1.5', '€1.99', '12/02/2026', 'No', '']); // the last cell holds the row's menu button
    // shown below the table and announced politely after loading (a status)
    await vi.waitFor(() => expect(screen.getAllByRole('status').some((status) => status.textContent === 'Entries: 60'))
      .toBe(true));
    expect(screen.getAllByText('Entries: 60')).toHaveLength(2);
    // one landmark per list: the scrolling region, named after the list
    expect(screen.getAllByRole('region', { name: 'Demo items' })).toHaveLength(1);
    expect(screen.getByText('Page 1 of 3')).toBeInTheDocument();
    expect(screen.getByRole('columnheader', { name: 'Name' })).toHaveAttribute('aria-sort', 'ascending');
    expect(screen.getByRole('columnheader', { name: 'Quantity' })).toHaveAttribute('aria-sort', 'none');
    expect(screen.getByRole('columnheader', { name: 'Active' })).not.toHaveAttribute('aria-sort');
  });

  it('M1-W0 (3) W00.6: the count is announced through the shared live region after every load, the same count too',
    async () => {
      const { server, user } = await renderDemo();
      const region = screen.getAllByRole('status').find((status) => status.classList.contains('visually-hidden'));
      await vi.waitFor(() => expect(region).toHaveTextContent('Entries: 60'));
      const seen: string[] = [];
      new MutationObserver(() => seen.push(region?.textContent ?? '')).observe(region as HTMLElement,
        { subtree: true, childList: true, characterData: true });
      await user.click(within(screen.getByRole('columnheader', { name: 'Quantity' })).getByRole('button'));
      await vi.waitFor(() => expect(listQuery(server).get('sort')).toBe('quantity,asc'));
      await vi.waitFor(() => expect(seen).toEqual(['', 'Entries: 60']));
    });

  it('W00.6: a click on a column head sorts by it, a second click reverses; sorting starts at the first page',
    async () => {
      const { server, user } = await renderDemo();
      await user.click(screen.getByRole('button', { name: 'Next page' }));
      await vi.waitFor(() => expect(listQuery(server).get('page')).toBe('1'));
      await user.click(within(screen.getByRole('columnheader', { name: 'Quantity' })).getByRole('button'));
      await vi.waitFor(() => expect(Object.fromEntries(listQuery(server)))
        .toEqual({ page: '0', size: '25', sort: 'quantity,asc' }));
      expect(screen.getByRole('columnheader', { name: 'Quantity' })).toHaveAttribute('aria-sort', 'ascending');
      // keyboard: the sort button is a real button
      within(screen.getByRole('columnheader', { name: 'Quantity' })).getByRole('button').focus();
      await user.keyboard('{Enter}');
      await vi.waitFor(() => expect(listQuery(server).get('sort')).toBe('quantity,desc'));
      await vi.waitFor(() => expect(rowNames()[0]).toBe('Item 60'));
      expect(screen.getByRole('columnheader', { name: 'Quantity' })).toHaveAttribute('aria-sort', 'descending');
      expect(screen.getByRole('columnheader', { name: 'Name' })).toHaveAttribute('aria-sort', 'none');
    });

  it('W00.6: paging (first, previous, next, last) and the page size as the server expects them', async () => {
    const { server, user } = await renderDemo();
    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Last page' }));
    await vi.waitFor(() => expect(screen.getByText('Page 3 of 3')).toBeInTheDocument());
    expect(listQuery(server).get('page')).toBe('2');
    expect(rowNames()).toHaveLength(10);
    expect(screen.getByRole('button', { name: 'Next page' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Previous page' }));
    await vi.waitFor(() => expect(listQuery(server).get('page')).toBe('1'));
    await user.click(screen.getByRole('button', { name: 'First page' }));
    await vi.waitFor(() => expect(listQuery(server).get('page')).toBe('0'));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Entries per page' }), '50');
    await vi.waitFor(() => expect(Object.fromEntries(listQuery(server)))
      .toEqual({ page: '0', size: '50', sort: 'name,asc' }));
    await vi.waitFor(() => expect(screen.getByText('Page 1 of 2')).toBeInTheDocument());
  });

  it('Q-UX-2: search and typed filters are sent as the endpoint\'s parameters; text waits for a pause in typing',
    async () => {
      const { server, user } = await renderDemo();
      const before = server.requestsTo('GET', DEMO_PATH).length;
      await steadyUser().type(screen.getByRole('searchbox', { name: 'Search items' }), 'item 1');
      await vi.waitFor(() => expect(listQuery(server).get('q')).toBe('item 1'), WAIT);
      // one request after typing six characters, not six
      expect(server.requestsTo('GET', DEMO_PATH).length).toBe(before + 1);
      await user.selectOptions(screen.getByRole('combobox', { name: 'Category' }), 'Dairy');
      await pageBecomes(() => expect(listQuery(server).get('category')).toBe('Dairy'));
      await user.selectOptions(screen.getByRole('combobox', { name: 'Active' }), 'true');
      await pageBecomes(() => expect(listQuery(server).get('active')).toBe('true'));
      await user.type(bestBefore('From'), '2026-12-03');
      await pageBecomes(() => expect(listQuery(server).get('from')).toBe('2026-12-03'));
      await user.type(screen.getByLabelText('Note'), 'x');
      await vi.waitFor(() => expect(listQuery(server).get('note')).toBe('x'), WAIT);
      expect(Object.fromEntries(listQuery(server))).toEqual({
        page: '0', size: '25', sort: 'name,asc', q: 'item 1', category: 'Dairy', active: 'true', from: '2026-12-03',
        note: 'x',
      });
      await user.click(screen.getAllByRole('button', { name: 'Reset filters' })[0] as HTMLElement);
      await pageBecomes(() => expect(Object.fromEntries(listQuery(server)))
        .toEqual({ page: '0', size: '25', sort: 'name,asc' }));
      expect(screen.getByRole('searchbox', { name: 'Search items' })).toHaveValue('');
      expect(screen.getByRole('combobox', { name: 'Category' })).toHaveValue('');
    });

  it('W00.6: an answer to an outdated request is never shown (no stale page after a quick filter change)',
    async () => {
      let releaseSlow: (() => void) | undefined;
      const { server, user } = await renderDemo();
      const items = manyItems();
      server.on('GET', DEMO_PATH, async (request) => {
        const params = new URL(request.url).searchParams;
        const category = params.get('category');
        const content = items.filter((item) => category === null || item.category === category).slice(0, 3);
        if (category === 'Dairy') {
          await new Promise<void>((resolve) => {
            releaseSlow = resolve;
          });
        }
        return jsonResponse({ content, page: 0, size: 25, totalElements: content.length });
      });
      await user.selectOptions(screen.getByRole('combobox', { name: 'Category' }), 'Dairy');
      await vi.waitFor(() => expect(releaseSlow).toBeDefined(), WAIT);
      await user.selectOptions(screen.getByRole('combobox', { name: 'Category' }), 'Bakery');
      await vi.waitFor(() => expect(rowNames()).toEqual(['Item 02', 'Item 05', 'Item 08']), WAIT);
      releaseSlow?.();
      await settle();
      expect(rowNames()).toEqual(['Item 02', 'Item 05', 'Item 08']);
      const dairy = server.requestsTo('GET', DEMO_PATH).find((request) => request.url.includes('category=Dairy'));
      expect(dairy?.signal.aborted).toBe(true);
    });

  it('W00.6: empty list, no match for the filters (with reset) and a failure with retry', async () => {
    let failing = true;
    const { server, user } = await renderDemo([], {
      before: (fake) => fake.on('GET', DEMO_PATH, (request) => (new URL(request.url).searchParams.has('q') && failing
        ? problemResponse(500, 'INTERNAL', 'Boom') : jsonResponse({ content: [], page: 0, size: 25, totalElements: 0 }))),
    });
    expect(screen.getByText('There are no entries yet.')).toBeInTheDocument();
    // it stands where the region does, however wide the heads of the columns are
    expect(screen.getByText('There are no entries yet.').closest('.data-table__region--state .data-table__state-text')).not.toBeNull();
    await user.type(screen.getByRole('searchbox', { name: 'Search items' }), 'zz');
    expect(await screen.findByRole('alert', {}, WAIT)).toHaveTextContent('The list could not be loaded.');
    failing = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await onPage(() => screen.queryByText('No entries match the search and the filters.'))).toBeInTheDocument();
    expect(server.requestsTo('GET', DEMO_PATH).length).toBeGreaterThanOrEqual(3);
  });

  it('M1-W0b (D) Q-I18N-3, W00.6: the server\'s reason of a refused list is not shown in another language', async () => {
    const { server, user } = await renderDemo([], {
      before: (fake) => fake.on('GET', DEMO_PATH, (request) => (new URL(request.url).searchParams.has('q')
        ? problemResponse(404, 'NOT_FOUND', 'An English reason.')
        : jsonResponse({ content: [], page: 0, size: 25, totalElements: 0 }))),
    });
    await user.type(screen.getByRole('searchbox', { name: 'Search items' }), 'zz');
    expect(await screen.findByRole('alert', {}, WAIT)).toHaveTextContent('An English reason.');
    await switchLanguage(server, user, 'Deutsch');
    expect(screen.getByRole('alert')).toHaveTextContent('Die Liste konnte nicht geladen werden.');
    await switchLanguage(server, user, 'English');
    expect(screen.getByRole('alert')).toHaveTextContent('An English reason.');
  });

  it('W00.6: columns can be hidden and shown; one column always stays', async () => {
    const { user } = await renderDemo();
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    expect(screen.getByRole('button', { name: 'Columns' })).toHaveAttribute('aria-expanded', 'true');
    expect(screen.queryByRole('checkbox', { name: 'Name' })).toBeNull(); // the row's name cannot be hidden
    await user.click(screen.getByRole('checkbox', { name: 'Price' }));
    await user.click(screen.getByRole('checkbox', { name: 'Changed' }));
    expect(columnHeads()).toEqual(['Name', 'Category', 'Quantity', 'Best before', 'Changed', 'Active']);
    await user.keyboard('{Escape}');
    expect(screen.getByRole('button', { name: 'Columns' })).toHaveAttribute('aria-expanded', 'false');
    expect(screen.getByRole('button', { name: 'Columns' })).toHaveFocus();
  });

  it.each([
    ['starts at the button, not over the navigation', { left: 225, right: 1000 }, 264, false],
    ['ends at the button where it would leave the content', { left: 225, right: 1000 }, 800, true],
    ['ends at the button where it would leave the viewport', { left: 0, right: 2000 }, 900, true],
    ['starts at the button where neither side has room', { left: 0, right: 300 }, 100, false],
  ])('W00.6: the panel of columns %s', async (_case, content, button, ends) => {
    const { user } = await renderDemo();
    const opener = screen.getByRole('button', { name: 'Columns' });
    const place = (element: Element | null, left: number, width: number) =>
      vi.spyOn(element!, 'getBoundingClientRect').mockReturnValue(new DOMRect(left, 300, width, 40));
    place(screen.getByRole('main'), content.left, content.right - content.left);
    place(opener.closest('.list-columns'), button, 100);
    vi.spyOn(HTMLFieldSetElement.prototype, 'getBoundingClientRect').mockReturnValue(new DOMRect(button, 340, 224, 200));
    await user.click(opener);
    expect(screen.getByRole('checkbox', { name: 'Price' }).closest('fieldset')?.classList
      .contains('list-columns__panel--end')).toBe(ends);
  });

  it('W00: the popups of a list (columns, multi-choice filter, row menu) lie above the notices', async () => {
    const { user } = await renderDemo();
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    const columns = screen.getByRole('checkbox', { name: 'Price' });
    expect(layerOf(columns)).toBe(LAYER.popups);
    await user.keyboard('{Escape}');
    await user.click(screen.getByText('Categories: All'));
    expect(layerOf(within(screen.getByRole('group', { name: 'Categories' })).getByRole('checkbox', { name: 'Fruit' })))
      .toBe(LAYER.popups);
    await user.click(screen.getByRole('button', { name: 'Actions for Item 02' }));
    expect(layerOf(await screen.findByRole('menuitem', { name: 'Edit item' }))).toBeGreaterThan(LAYER.notices);
    expect(LAYER.popups).toBeGreaterThan(LAYER.notices);
  });

  it('Q-UX-2: sort, page size, columns and filters are stored at the user (debounced, the last state wins)',
    async () => {
      const { server } = await renderDemo();
      const user = steadyUser();
      await user.click(within(screen.getByRole('columnheader', { name: 'Price' })).getByRole('button'));
      await user.selectOptions(screen.getByRole('combobox', { name: 'Entries per page' }), '100');
      await user.click(screen.getByRole('button', { name: 'Columns' }));
      await user.click(screen.getByRole('checkbox', { name: 'Category' }));
      await user.click(screen.getByRole('checkbox', { name: 'Changed' }));
      await user.selectOptions(screen.getByRole('combobox', { name: 'Active' }), 'false');
      await user.type(screen.getByRole('searchbox', { name: 'Search items' }), 'item');
      const last = { sort: 'price,asc', size: 100, columns: { category: false, updatedAt: true },
        filters: { active: false } };
      await vi.waitFor(() => expect(server.views.get('demo.items')?.content).toEqual(last), WAIT);
      await flushViewSaves();
      // the last state is stored; the steps came faster than the pause, so it took one save (debounce: viewMemory.spec)
      expect(server.views.get('demo.items')).toEqual({ version: 0, content: last });
      expect(server.requestsTo('PUT', VIEW_PATH)).toHaveLength(1);
      // neither the search nor the page number is remembered
      expect(JSON.stringify(server.views.get('demo.items'))).not.toContain('item');
    });

  it('Q-UX-2: the remembered view applies at the next visit, before the first page is loaded', async () => {
    const { server } = await renderDemo(manyItems(), {
      before: (fake) => fake.views.set('demo.items', { version: 3, content: {
        sort: 'quantity,desc', size: 50, columns: { category: false, updatedAt: true },
        filters: { category: 'Fruit', bestBefore: { from: '2026-12-01', to: '' } },
      } }),
    });
    expect(server.requestsTo('GET', DEMO_PATH)).toHaveLength(1);
    expect(Object.fromEntries(listQuery(server))).toEqual({
      page: '0', size: '50', sort: 'quantity,desc', category: 'Fruit', from: '2026-12-01',
    });
    expect(columnHeads()).toEqual(['Name', 'Quantity', 'Price', 'Best before', 'Changed', 'Active']);
    expect(screen.getByRole('combobox', { name: 'Category' })).toHaveValue('Fruit');
    expect(bestBefore('From')).toHaveValue('2026-12-01');
    expect(screen.getByRole('combobox', { name: 'Entries per page' })).toHaveValue('50');
    expect(server.requestsTo('PUT', VIEW_PATH)).toHaveLength(0);
  });

  it('Q-UX-2: a stored view that no longer fits is repaired piece by piece, never an error', async () => {
    const { server } = await renderDemo(manyItems(), {
      before: (fake) => fake.views.set('demo.items', { version: 1, content: {
        sort: 'removedColumn,asc', size: 33, columns: { gone: false, price: 'no', name: false, category: false },
        filters: { removed: 'x', category: 'Vegetables', active: 'yes', note: 'kept', bestBefore: { from: 'soon' } },
        unknown: true,
      } }),
    });
    await vi.waitFor(() => expect(Object.fromEntries(listQuery(server)))
      .toEqual({ page: '0', size: '25', sort: 'name,asc', note: 'kept' }));
    expect(columnHeads()).toEqual(['Name', 'Quantity', 'Price', 'Best before', 'Active']);
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('Q-UX-2: a save conflict (stored in another tab meanwhile) reloads the version and saves again', async () => {
    const { server, user } = await renderDemo(manyItems(), {
      before: (fake) => fake.views.set('demo.items', { version: 0, content: { size: 50 } }),
    });
    server.views.set('demo.items', { version: 5, content: { size: 100 } }); // another tab saved meanwhile
    await user.click(within(screen.getByRole('columnheader', { name: 'Price' })).getByRole('button'));
    await vi.waitFor(() => expect(server.views.get('demo.items')?.version).toBe(6), WAIT);
    expect(server.views.get('demo.items')?.content).toEqual({ sort: 'price,asc', size: 50 });
    expect(server.requestsTo('PUT', VIEW_PATH)).toHaveLength(2);
    expect(screen.queryByText(/could not be saved/)).toBeNull();
  });

  it('Q-UX-2: a failure to save shows one unobtrusive message; the list keeps working', async () => {
    const { server, user } = await renderDemo(manyItems(), {
      before: (fake) => fake.on('PUT', VIEW_PATH, () => problemResponse(422, 'VIEW_STATE_LIMIT_REACHED', 'Full')),
    });
    await user.click(within(screen.getByRole('columnheader', { name: 'Price' })).getByRole('button'));
    const message = 'Sorting, columns and filters of this list could not be saved for your next visit.';
    expect(await screen.findByText(message, {}, WAIT)).toBeInTheDocument();
    await user.click(within(screen.getByRole('columnheader', { name: 'Quantity' })).getByRole('button'));
    await vi.waitFor(() => expect(server.requestsTo('PUT', VIEW_PATH)).toHaveLength(2), WAIT);
    expect(screen.getAllByText(message)).toHaveLength(1);
    expect(listQuery(server).get('sort')).toBe('quantity,asc');
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText(message)).toBeNull();
  });

  it('Q-UX-2: a pending save is sent when the user leaves the list', async () => {
    const { server, user, router } = await renderDemo();
    await user.click(within(screen.getByRole('columnheader', { name: 'Price' })).getByRole('button'));
    await router.push('/');
    await vi.waitFor(() => expect(server.views.get('demo.items')?.content).toEqual({ sort: 'price,asc' }));
  });

  it('W00.6: the last page shrinks away (entries deleted elsewhere): the list shows the new last page', async () => {
    const items = manyItems(30);
    const { server, user } = await renderDemo(items);
    items.splice(20);
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await vi.waitFor(() => expect(rowNames()).toEqual(['Item 01', 'Item 02', 'Item 03', 'Item 04', 'Item 05',
      'Item 06', 'Item 07', 'Item 08', 'Item 09', 'Item 10', 'Item 11', 'Item 12', 'Item 13', 'Item 14', 'Item 15',
      'Item 16', 'Item 17', 'Item 18', 'Item 19', 'Item 20']));
    expect(listQuery(server).get('page')).toBe('0');
  });

  it('W00.6: a request the server refuses shows its detail once, without repeating', async () => {
    const { server, user } = await renderDemo(manyItems(), {
      before: (fake) => fake.on('GET', DEMO_PATH, (request) => (new URL(request.url).searchParams.get('sort')
        === 'quantity,asc' ? problemResponse(400, 'VALIDATION_FAILED', 'The list cannot be sorted by quantity.')
        : jsonResponse({ content: [], page: 0, size: 25, totalElements: 0 }))),
    });
    const before = server.requestsTo('GET', DEMO_PATH).length;
    await user.click(within(screen.getByRole('columnheader', { name: 'Quantity' })).getByRole('button'));
    expect(await screen.findByText('The list cannot be sorted by quantity.')).toBeInTheDocument();
    await settle();
    expect(server.requestsTo('GET', DEMO_PATH)).toHaveLength(before + 1);
  });

  it('Q-UX-2: a remembered state the server refuses falls back to the defaults once and is overwritten', async () => {
    const { server } = await renderDemo(manyItems(), {
      before: (fake) => {
        fake.views.set('demo.items', { version: 0, content: { sort: 'price,asc', filters: { category: 'Fruit' } } });
        const original = fake.handlerFor('GET', DEMO_PATH);
        fake.on('GET', DEMO_PATH, (request) => (new URL(request.url).searchParams.get('sort') === 'price,asc'
          ? problemResponse(400, 'VALIDATION_FAILED', 'Unknown sort field: price.') : original(request)));
      },
    });
    expect(server.requestsTo('GET', DEMO_PATH).map((request) => new URL(request.url).search))
      .toEqual(['?page=0&size=25&sort=price%2Casc&category=Fruit', '?page=0&size=25&sort=name%2Casc']);
    expect(rowNames()[0]).toBe('Item 01');
    expect(screen.queryByText('Unknown sort field: price.')).toBeNull();
    await vi.waitFor(() => expect(server.views.get('demo.items')).toEqual({ version: 1,
      content: { sort: 'name,asc' } }), WAIT);
  });

  it.each([404, 403, 409, 422])('Q-UX-2: a %i on the first load shows the detail and keeps the remembered view',
    async (status) => {
      const { server } = await renderDemo(manyItems(), {
        before: (fake) => {
          fake.views.set('demo.items', { version: 0, content: { sort: 'price,asc' } });
          fake.on('GET', DEMO_PATH, () => problemResponse(status, 'SOME_CODE', 'The group no longer exists.'));
        },
      });
      expect(await screen.findByRole('alert')).toHaveTextContent('The group no longer exists.');
      await settle();
      expect(server.requestsTo('GET', DEMO_PATH)).toHaveLength(1);
      await flushViewSaves();
      expect(server.requestsTo('PUT', VIEW_PATH)).toHaveLength(0);
      expect(server.views.get('demo.items')).toEqual({ version: 0, content: { sort: 'price,asc' } });
    });

  it('Q-UX-2: after a context change a refused request no longer counts as a refused remembered view',
    async () => {
      const { server, router } = await renderDemo(manyItems(), {
        before: (fake) => {
          fake.views.set('demo.items', { version: 0, content: { sort: 'price,asc' } });
          const original = fake.handlerFor('GET', DEMO_PATH);
          fake.on('GET', DEMO_PATH, (request) => (new URL(request.url).searchParams.get('group') === 'x'
            ? problemResponse(400, 'VALIDATION_FAILED', 'Unknown group x.') : original(request)));
        },
      });
      await router.push('/demo?group=x');
      expect(await screen.findByRole('alert')).toHaveTextContent('Unknown group x.');
      await settle();
      await flushViewSaves();
      expect(server.views.get('demo.items')).toEqual({ version: 0, content: { sort: 'price,asc' } });
      expect(listQuery(server).get('sort')).toBe('price,asc');
    });

  it.each([
    ['no calendar date', { from: '2026-02-30', to: '' }],
    ['out of range', { from: '0000-99-99', to: '' }],
    ['before 1900', { from: '1899-12-31', to: '' }],
    ['reversed', { from: '2026-12-10', to: '2026-12-01' }],
  ])('Q-UX-2: a remembered date range that is %s is dropped, never sent', async (_case, range) => {
    const { server } = await renderDemo(manyItems(), {
      before: (fake) => fake.views.set('demo.items', { version: 0, content: { filters: { bestBefore: range } } }),
    });
    expect(server.requestsTo('GET', DEMO_PATH).map((request) => new URL(request.url).search))
      .toEqual(['?page=0&size=25&sort=name%2Casc']);
    expect(bestBefore('From')).toHaveValue('');
  });

  it('W00.6: a typed range whose start is after its end says so and sends no dates', async () => {
    const { server, user } = await renderDemo();
    await user.type(bestBefore('From'), '2026-12-10');
    await vi.waitFor(() => expect(listQuery(server).get('from')).toBe('2026-12-10'));
    await user.type(bestBefore('To'), '2026-12-01');
    expect(await screen.findByText('The start must not be after the end.')).toBeInTheDocument();
    expect(bestBefore('To')).toHaveAttribute('aria-invalid', 'true');
    await vi.waitFor(() => expect(listQuery(server).has('from')).toBe(false));
    expect(listQuery(server).has('to')).toBe(false);
  });

  it('Q-UX-2: a remembered choice the loaded options do not know is dropped; the list loads again without it',
    async () => {
      let releaseCategories: (() => void) | undefined;
      const { server } = await renderDemo(manyItems(), {
        before: (fake) => {
          fake.views.set('demo.items', { version: 0, content: { filters: { category: 'Vegetables' } } });
          fake.on('GET', '/api/v1/demo/categories', async () => {
            await new Promise<void>((resolve) => {
              releaseCategories = resolve;
            });
            return jsonResponse(['Dairy', 'Fruit']);
          });
        },
      });
      expect(listQuery(server).get('category')).toBe('Vegetables');
      releaseCategories?.();
      await vi.waitFor(() => expect(listQuery(server).has('category')).toBe(false));
      expect(server.requestsTo('GET', DEMO_PATH)).toHaveLength(2);
      expect(screen.getByRole('combobox', { name: 'Category' })).toHaveValue('');
      await vi.waitFor(() => expect(server.views.get('demo.items')?.content).toEqual({ sort: 'name,asc' }), WAIT);
    });

  it('Q-UX-2: a remembered choice that the options know is kept', async () => {
    const { server } = await renderDemo(manyItems(), {
      before: (fake) => fake.views.set('demo.items', { version: 0, content: { filters: { category: 'Fruit' } } }),
    });
    await settle();
    expect(server.requestsTo('GET', DEMO_PATH)).toHaveLength(1);
    expect(screen.getByRole('combobox', { name: 'Category' })).toHaveValue('Fruit');
  });

  async function signOutNow(user: ReturnType<typeof userEvent.setup>): Promise<void> {
    await user.click(screen.getByRole('button', { name: /User menu/ }));
    await user.click(within(await onPage(() => screen.queryByRole('menuitem', { name: 'Sign out' }))).getByText('Sign out'));
    await onPage(() => screen.queryByRole('button', { name: 'Sign in' }));
  }

  it('Q-UX-2: a view change right before signing out is saved before the session ends', async () => {
    const { server, user } = await renderDemo();
    await user.click(within(screen.getByRole('columnheader', { name: 'Price' })).getByRole('button'));
    await signOutNow(user);
    const order = server.requests.map((request) => `${request.method} ${new URL(request.url).pathname}`);
    expect(order.indexOf(`PUT ${VIEW_PATH}`)).toBeGreaterThan(-1);
    expect(order.indexOf(`PUT ${VIEW_PATH}`)).toBeLessThan(order.indexOf('POST /api/v1/auth/logout'));
    expect(server.views.get('demo.items')?.content).toEqual({ sort: 'price,asc' });
  });

  it('Q-UX-2: a failing last save before signing out is not reported', async () => {
    const { user } = await renderDemo(manyItems(), {
      before: (fake) => fake.on('PUT', VIEW_PATH, () => problemResponse(500, 'INTERNAL', 'Boom')),
    });
    await user.click(within(screen.getByRole('columnheader', { name: 'Price' })).getByRole('button'));
    await signOutNow(user);
    await settle();
    expect(screen.queryByText(/could not be saved/)).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('Q-UX-2: the first load waits for the remembered view; changes made meanwhile are kept, the rest applies',
    async () => {
      let releaseView: (() => void) | undefined;
      const app = await renderApp('/demo', {
        user: testUser(), features: [...FEATURES, demoFeature],
        before: (server) => {
          installDemoServer(server, manyItems());
          server.views.set('demo.items', { version: 2, content: { sort: 'price,desc',
            filters: { category: 'Fruit', active: true } } });
          const original = server.handlerFor('GET', VIEW_PATH);
          server.on('GET', VIEW_PATH, async (request) => {
            await new Promise<void>((resolve) => {
              releaseView = resolve;
            });
            return original(request);
          });
        },
      });
      const user = userEvent.setup();
      await screen.findByRole('table', { name: 'Demo items' });
      await vi.waitFor(() => expect(releaseView).toBeDefined());
      await user.click(within(screen.getByRole('columnheader', { name: 'Quantity' })).getByRole('button'));
      await user.selectOptions(screen.getByRole('combobox', { name: 'Category' }), 'Dairy');
      expect(app.server.requestsTo('GET', DEMO_PATH)).toHaveLength(0);
      releaseView?.();
      await vi.waitFor(() => expect(app.server.requestsTo('GET', DEMO_PATH)).toHaveLength(1));
      await settle();
      expect(app.server.requestsTo('GET', DEMO_PATH)).toHaveLength(1);
      expect(Object.fromEntries(listQuery(app.server))).toEqual({ page: '0', size: '25', sort: 'quantity,asc',
        category: 'Dairy', active: 'true' });
      await vi.waitFor(() => expect(app.server.views.get('demo.items')?.content).toEqual({ sort: 'quantity,asc',
        filters: { category: 'Dairy', active: true } }), WAIT);
    });

  it('Q-UX-2: "nothing stored" is a 200 with only the view key: defaults apply, the first save sends no version',
    async () => {
    const nothingStored: ViewStateResponse = { viewKey: 'demo.items' };
    const { server, user } = await renderDemo(manyItems(), {
      before: (fake) => fake.on('GET', VIEW_PATH, () => jsonResponse(nothingStored)),
    });
    expect(Object.fromEntries(listQuery(server))).toEqual({ page: '0', size: '25', sort: 'name,asc' });
    await user.click(within(screen.getByRole('columnheader', { name: 'Price' })).getByRole('button'));
    await vi.waitFor(() => expect(server.requestsTo('PUT', VIEW_PATH)).toHaveLength(1), WAIT);
    expect(await server.requestsTo('PUT', VIEW_PATH)[0]?.clone().json()).toEqual({ content: { sort: 'price,asc' } });
  });

  it('W00.6: row actions are a last column with a menu per row, named after the row, never hideable', async () => {
    const { user, router } = await renderDemo();
    const heads = screen.getAllByRole('columnheader');
    expect(heads.at(-1)?.textContent.trim()).toBe('Actions');
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    expect(screen.queryByRole('checkbox', { name: 'Actions' })).toBeNull();
    await user.keyboard('{Escape}');
    await chooseRowAction(user, 'Item 02', 'Edit item');
    await routeIs(router, (route) => expect(route.fullPath).toBe('/demo/2'));
  });

  it('W00.6: showRowActions takes the column of row actions away and brings it back while the page is open',
    async () => {
      const { router } = await renderDemo();
      expect(screen.getByRole('columnheader', { name: 'Actions' })).toBeInTheDocument();
      await router.push({ query: { actions: 'off' } });
      await vi.waitFor(() => expect(screen.queryByRole('columnheader', { name: 'Actions' })).toBeNull());
      expect(screen.queryByRole('button', { name: /^Actions for / })).toBeNull();
      expect(screen.getAllByRole('row')[1]?.querySelectorAll('th, td')).toHaveLength(
        screen.getAllByRole('columnheader').length);
      await router.push({ query: {} });
      expect(await screen.findByRole('columnheader', { name: 'Actions' })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Actions for Item 02' })).toBeInTheDocument();
    });

  it('W00.7: delete asks with the name, sends If-Match with the version and reloads the list', async () => {
    const { user, server } = await renderDemo(manyItems(3));
    await chooseRowAction(user, 'Item 02', 'Delete');
    const question = await screen.findByRole('alertdialog', { name: 'Delete “Item 02”?' });
    await user.click(within(question).getByRole('button', { name: 'Cancel' }));
    expect(server.requestsTo('DELETE', `${DEMO_PATH}/2`)).toHaveLength(0);
    await chooseRowAction(user, 'Item 02', 'Delete');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(rowNames()).toEqual(['Item 01', 'Item 03']));
    expect(server.requestsTo('DELETE', `${DEMO_PATH}/2`)[0]?.headers.get('If-Match')).toBe('"0"');
  });

  it('W00.7: a delete refused as changed meanwhile or still in use says why; nothing is deleted', async () => {
    const items = [demoItem(1), demoItem(2, { name: IN_USE_NAME })];
    const { user, server } = await renderDemo(items);
    (items[0] as DemoItem).version = 5; // changed by someone else after the list was loaded
    const remove = async (name: string) => {
      await chooseRowAction(user, name, 'Delete');
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    };
    await remove('Item 01');
    expect(await screen.findByText(
      '“Item 01” was changed meanwhile, so it was not deleted. Please check it and try again.')).toBeInTheDocument();
    await remove(IN_USE_NAME);
    expect(await screen.findByText('“In use” is still used by 3 bookings.')).toBeInTheDocument();
    expect(rowNames()).toEqual(['In use', 'Item 01']);
    expect(server.requestsTo('DELETE', `${DEMO_PATH}/1`)).toHaveLength(1);
  });

  it('W00.6: a change of the context goes back to page 1 and loads again; it is never remembered', async () => {
    const items = manyItems().map((item) => ({ ...item, group: item.id % 2 === 0 ? 'b' : 'a' }));
    const { user, server, router } = await renderDemo(items);
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await vi.waitFor(() => expect(listQuery(server).get('page')).toBe('1'));
    await router.push('/demo?group=b');
    await vi.waitFor(() => expect(Object.fromEntries(listQuery(server))).toEqual({ page: '0', size: '25',
      sort: 'name,asc', group: 'b' }));
    await vi.waitFor(() => expect(rowNames()[0]).toBe('Item 02'));
    await settle();
    expect(server.requestsTo('PUT', VIEW_PATH)).toHaveLength(0);
  });

  it('W00.6: reload({ toFirstPage }) after creating shows the first page', async () => {
    const { user, server } = await renderDemo();
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await vi.waitFor(() => expect(listQuery(server).get('page')).toBe('1'));
    await user.click(screen.getByRole('button', { name: 'New item' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Aaa');
    await user.type(within(dialog).getByRole('textbox', { name: 'Quantity' }), '1');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(listQuery(server).get('page')).toBe('0'));
  });

  it('Q-UX-2: a multi-choice filter sends every chosen value, is remembered, and drops unknown values', async () => {
    const { user, server } = await renderDemo(manyItems(), {
      before: (fake) => fake.views.set('demo.items', { version: 1, content: {
        sort: 'name,asc', filters: { categories: ['Fruit', 'Gone'] } } }),
    });
    expect(listQuery(server).getAll('categories')).toEqual(['Fruit']);
    const group = screen.getByRole('group', { name: 'Categories' });
    expect(within(group).getByRole('checkbox', { name: 'Fruit' })).toBeChecked();
    await user.click(screen.getByText('Categories: 1 chosen'));
    await user.click(within(group).getByRole('checkbox', { name: 'Dairy' }));
    await vi.waitFor(() => expect(listQuery(server).getAll('categories')).toEqual(['Dairy', 'Fruit']));
    expect(screen.getByText('Categories: 2 chosen')).toBeInTheDocument();
    await vi.waitFor(() => expect(server.views.get('demo.items')?.content).toEqual({ sort: 'name,asc',
      filters: { categories: ['Dairy', 'Fruit'] } }), WAIT);
  });

  it('Q-UX-2: a number range is typed in the user\'s language, checked, sent canonical and remembered', async () => {
    const { user, server } = await renderDemo(manyItems(), { user: testUser({ language: 'de' }) });
    const range = screen.getByRole('group', { name: 'Mengenbereich' });
    await user.type(within(range).getByLabelText('Von'), '1,5');
    await user.type(within(range).getByLabelText('Bis'), '1');
    await user.tab();
    expect(within(range).getByLabelText('Bis')).toHaveAccessibleDescription('„Von“ darf nicht größer als „Bis“ sein.');
    expect(listQuery(server).get('minQuantity')).toBeNull();
    await user.type(within(range).getByLabelText('Bis'), '2,25');
    await vi.waitFor(() => expect(listQuery(server).get('maxQuantity')).toBe('12.25'));
    expect(listQuery(server).get('minQuantity')).toBe('1.5');
    await vi.waitFor(() => expect(server.views.get('demo.items')?.content).toEqual({ sort: 'name,asc',
      filters: { quantity: { min: '1.5', max: '12.25' } } }), WAIT);
  });

  it('Q-UX, W00.6: the search takes the room that is left, a choice the width of its options up to a limit', async () => {
    await renderDemo();
    const itemOf = (control: HTMLElement) => {
      const all = [...document.querySelector('.list-filters')?.children ?? []];
      return getComputedStyle(all.find((item) => item.contains(control)) as Element);
    };
    const style = loadFilterStyles();
    try {
      const search = itemOf(screen.getByRole('searchbox'));
      expect([search.flexGrow, search.width]).toEqual(['1', '256px']); // 16 rem
      const selects = [...document.querySelectorAll<HTMLElement>('.list-filters select')];
      expect(selects.length).toBeGreaterThan(1); // a choice and a yes/no filter
      for (const select of selects) {
        const { width, minWidth, maxWidth } = itemOf(select);
        expect([width, minWidth, maxWidth]).toEqual(['auto', '160px', '288px']); // 10 to 18 rem
      }
    } finally {
      style.remove();
    }
  });

  it('M1-W0b W00.6, W24.1: the unfolded choices of a multi-choice filter lie above the list and push nothing down',
    async () => {
      const { user } = await renderDemo();
      const summary = screen.getByText('Categories: All');
      const choices = screen.getByRole('group', { name: 'Categories', hidden: true });
      const style = loadFilterStyles();
      try {
        expect(getComputedStyle(choices).position).not.toBe('absolute');
        await user.click(summary);
        expect(choices.closest('details')).toHaveAttribute('open');
        expect(getComputedStyle(choices).position).toBe('absolute');
        expect(getComputedStyle(choices.closest('.list-filters__multi') as Element).position).toBe('relative');
        expect(layerOf(choices)).toBe(LAYER.popups);
      } finally {
        style.remove();
      }
    });

  it('M1-W0b (N1) W00.6, Q-UX-1: the popups of columns and a multi-choice filter close on Escape, a press beside them '
    + 'and when the focus leaves', async () => {
    const { user } = await renderDemo();
    const columns = { opener: screen.getByRole('button', { name: 'Columns' }), first: 'Category',
      isOpen: () => screen.getByRole('button', { name: 'Columns' }).getAttribute('aria-expanded') === 'true' };
    const summary = screen.getByText('Categories: All');
    const filter = { opener: summary, first: 'Fruit', isOpen: () => summary.closest('details')?.open === true };
    for (const { opener, first, isOpen } of [columns, filter]) {
      const inside = () => screen.getByRole('checkbox', { name: first });
      await user.click(opener);
      expect(isOpen()).toBe(true);
      inside().focus();
      await user.keyboard('{Escape}');
      expect(isOpen()).toBe(false);
      expect(opener).toHaveFocus();

      await user.click(opener);
      inside().focus();
      await user.click(inside().closest('fieldset')?.querySelector('legend') as Element); // inside: stays open
      expect(isOpen()).toBe(true);
      await user.click(screen.getByText(/^Page 1 of/)); // text, takes no focus
      expect(isOpen()).toBe(false);

      await user.click(opener);
      inside().focus();
      screen.getByRole('searchbox', { name: 'Search items' }).focus();
      await settle();
      expect(isOpen()).toBe(false);
      expect(screen.getByRole('searchbox', { name: 'Search items' })).toHaveFocus();
    }
  });

  it('M1-W0b (N3) W00.6, Q-UX-1: on the last and the first page the focus stays in the pager', async () => {
    const { user } = await renderDemo();
    const pages = screen.getByRole('navigation', { name: 'Pages' });
    for (const [button, position] of [['Last page', 'Page 3 of 3'], ['Previous page', 'Page 2 of 3'],
      ['Previous page', 'Page 1 of 3'], ['Next page', 'Page 2 of 3'], ['Next page', 'Page 3 of 3'],
      ['First page', 'Page 1 of 3']] as const) {
      const pressed = screen.getByRole('button', { name: button });
      await user.click(pressed);
      await screen.findByText(position);
      await settle();
      expect(pressed.matches(':disabled') ? pages : pressed).toHaveFocus();
    }
  });

  it('M1-W2a W00.6, Q-UX-1: "reset filters" beside the filters and in the empty list goes, the focus stays in the list',
    async () => {
      const { user } = await renderDemo();
      const search = screen.getByRole('searchbox', { name: 'Search items' });
      await user.type(search, 'Item 01');
      await pageBecomes(() => expect(rowNames()).toEqual(['Item 01']));
      await user.click(screen.getByRole('button', { name: 'Reset filters' }));
      await pageBecomes(() => expect(screen.queryByRole('button', { name: 'Reset filters' })).toBeNull());
      await pageBecomes(() => expect(screen.getByRole('search')).toHaveFocus());
      await pageBecomes(() => expect(rowNames()).toHaveLength(25));
      await user.type(search, 'nothing like this');
      await onPage(() => screen.queryByText('No entries match the search and the filters.'));
      await user.click(within(screen.getByRole('table')).getByRole('button', { name: 'Reset filters' }));
      await pageBecomes(() => expect(screen.getByRole('region', { name: 'Demo items' })).toHaveFocus());
      await pageBecomes(() => expect(rowNames()).toHaveLength(25));
    });

  it('M1-W2a W00.6, Q-UX-1: "try again" keeps the focus while it fails and leaves it on the list once it works',
    async () => {
      let fails = true;
      const { user, server } = await renderDemo(manyItems(), { before: (fake) => {
        const answer = fake.handlerFor('GET', DEMO_PATH);
        fake.on('GET', DEMO_PATH, (request) => (fails ? problemResponse(500, 'INTERNAL_ERROR', 'Failed.')
          : answer(request)));
      } });
      const retry = await screen.findByRole('button', { name: 'Try again' });
      await user.click(retry);
      await vi.waitFor(() => expect(server.requestsTo('GET', DEMO_PATH)).toHaveLength(2));
      await settle();
      expect(retry).toHaveFocus();
      fails = false;
      await user.click(retry);
      await vi.waitFor(() => expect(rowNames()).toHaveLength(25));
      await vi.waitFor(() => expect(screen.getByRole('region', { name: 'Demo items' })).toHaveFocus());
    });
});
