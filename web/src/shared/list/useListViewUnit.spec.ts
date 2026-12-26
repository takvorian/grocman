import { afterEach, describe, expect, it, vi } from 'vitest';
import { reactive, ref } from 'vue';
import { textKey } from '@/shared/i18n';
import { setUpApp, withSetup } from '@/test/app';
import { testUser } from '@/test/fakeServer';
import type { ListColumn } from './columns';
import { booleanFilter, textFilter } from './filters';
import { EXPORT_REQUEST_TIMEOUT_MS, listHeaders, useListView, VIEW_WAIT_MS, type ListQuery } from './useListView';
import { flushViewSaves } from './viewMemory';
import { requestTimeout } from '@/api';

interface Row {
  id: number;
  name: string;
}

const VIEW_PATH = '/api/v1/me/views/test.runtime';
const NAME: ListColumn<Row> = { key: 'name', label: textKey('web.list.all'), value: (row) => row.name,
  sortField: 'name', hideable: false };
const custom = (key: string): ListColumn<Row> => ({ key, label: textKey('web.list.all'), value: () => key,
  sortField: key });

function recordingList(queries: ListQuery<Record<string, never>>[], viewKey = 'test.runtime') {
  return withSetup(() => useListView<Row>({
    viewKey, title: textKey('web.list.all'), columns: [NAME, custom('size')], rowKey: (row) => row.id,
    defaultSort: { field: 'name', direction: 'asc' },
    load: (query) => {
      queries.push(query);
      return Promise.resolve({ content: [{ id: 1, name: 'a' }], page: 0, size: query.size, totalElements: 1 });
    },
  }));
}

describe('useListView without a page (W00.6, Q-UX-2)', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('Q-UX-2: the first load waits for the remembered view at most VIEW_WAIT_MS; a later view is ignored', async () => {
    const { server } = setUpApp({ user: testUser() });
    let answer: ((response: Response) => void) | undefined;
    server.on('GET', '/api/v1/me/views/test.slow', () => new Promise<Response>((resolve) => {
      answer = resolve;
    }));
    vi.useFakeTimers();
    const queries: ListQuery<Record<string, never>>[] = [];
    const list = recordingList(queries, 'test.slow');
    await vi.advanceTimersByTimeAsync(VIEW_WAIT_MS - 1);
    expect(queries).toHaveLength(0);
    await vi.advanceTimersByTimeAsync(1);
    expect(queries.map((query) => query.sort)).toEqual([['name,asc']]);
    answer?.(new Response(JSON.stringify({ viewKey: 'test.slow', version: 1, content: { sort: 'size,desc' } }),
      { headers: { 'Content-Type': 'application/json' } }));
    await vi.advanceTimersByTimeAsync(5000);
    expect(queries).toHaveLength(1);
    expect(list.sort.value).toEqual({ field: 'name', direction: 'asc' });
  });

  it.each([
    [undefined, true, { filters: { name: 'b' } }],
    [false, null, {}],
  ])('Q-UX-2: with rememberFilters %s a stored filter becomes %s, and what is saved follows', async (rememberFilters, applied,
    saved) => {
    const { server } = setUpApp({ user: testUser() });
    server.views.set('test.runtime', { version: 1, content: { sort: 'size,desc', filters: { flag: true } } });
    const list = withSetup(() => useListView({
      viewKey: 'test.runtime', title: textKey('web.list.all'), columns: [NAME, custom('size')], rowKey: (row: Row) => row.id,
      ...(rememberFilters === undefined ? {} : { rememberFilters }),
      filters: { flag: booleanFilter(textKey('web.list.all'), { yes: textKey('web.list.yes'), no: textKey('web.list.no') }),
        name: textFilter(textKey('web.list.all')) },
      load: ({ size }) => Promise.resolve({ content: [], page: 0, size, totalElements: 0 }),
    }));
    await vi.waitFor(() => expect(list.status.value).toBe('ready'));
    expect(list.sort.value).toEqual({ field: 'size', direction: 'desc' });
    expect(list.filters.flag).toBe(applied);
    list.setFilter('flag', null);
    list.setFilter('name', 'b');
    list.sortBy('name');
    await flushViewSaves();
    expect(server.views.get('test.runtime')?.content).toEqual({ sort: 'name,asc', ...saved });
  });

  it('W00.6: export pages are marked, and their requests get the long timeout', async () => {
    setUpApp({ user: testUser() });
    Object.assign(URL, { createObjectURL: () => 'blob:test/1', revokeObjectURL: () => undefined });
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    const queries: ListQuery<Record<string, never>>[] = [];
    const list = recordingList(queries);
    await vi.waitFor(() => expect(list.status.value).toBe('ready'));
    await list.exportCsv();
    expect(queries.map((query) => query.exporting)).toEqual([false, true]);
    expect(listHeaders(queries[1] as ListQuery<Record<string, never>>))
      .toEqual(requestTimeout(EXPORT_REQUEST_TIMEOUT_MS));
    expect(listHeaders(queries[0] as ListQuery<Record<string, never>>)).toEqual({});
  });

  it('Q-UX-2: columns known at run time: a remembered choice and sort of a column that is gone are dropped', async () => {
    const { server } = setUpApp({ user: testUser() });
    server.views.set('test.runtime', { version: 3, content: { sort: 'color,desc', columns: { color: false } } });
    const columns = ref<readonly ListColumn<Row>[]>([NAME, custom('color'), custom('size')]);
    const queries: ListQuery<Record<string, never>>[] = [];
    const list = withSetup(() => useListView<Row>({
      viewKey: 'test.runtime', title: textKey('web.list.all'), columns, rowKey: (row) => row.id,
      defaultSort: { field: 'name', direction: 'asc' },
      load: (query) => {
        queries.push(query);
        return Promise.resolve({ content: [], page: 0, size: query.size, totalElements: 0 });
      },
    }));
    await vi.waitFor(() => expect(queries).toHaveLength(1));
    expect(queries[0]?.sort).toEqual(['color,desc']);
    expect(list.visibleColumns.value.map((column) => column.key)).toEqual(['name', 'size']);
    columns.value = [NAME, custom('size')]; // the custom field "color" was deleted
    await vi.waitFor(() => expect(queries).toHaveLength(2));
    expect(queries[1]?.sort).toEqual(['name,asc']);
    await vi.waitFor(() => expect(server.views.get('test.runtime')?.content).toEqual({ sort: 'name,asc' }),
      { timeout: 4000 });
    expect(server.requestsTo('PUT', VIEW_PATH)).toHaveLength(1);
    columns.value = [NAME, custom('size'), custom('weight')];
    expect(list.columns.value.map((column) => column.key)).toEqual(['name', 'size', 'weight']);
    expect(list.isVisible('weight')).toBe(true);
  });

  it('W00.6: a change deep inside the context goes to page 1 and loads again', async () => {
    setUpApp({ user: testUser() });
    const parent = reactive({ record: { id: 1 } });
    const queries: ListQuery<Record<string, never>, { record: { id: number } }>[] = [];
    const list = withSetup(() => useListView<Row, Record<string, never>, string, { record: { id: number } }>({
      viewKey: 'test.context', title: textKey('web.list.all'), columns: [NAME], rowKey: (row) => row.id,
      context: () => parent, // the same object every time: only a deep watch sees the change
      load: (query) => {
        queries.push(query);
        return Promise.resolve({ content: [{ id: 1, name: 'a' }], page: query.page, size: query.size, totalElements: 100 });
      },
    }));
    await vi.waitFor(() => expect(queries).toHaveLength(1));
    list.setPage(2);
    await vi.waitFor(() => expect(queries).toHaveLength(2));
    parent.record.id = 2;
    await vi.waitFor(() => expect(queries).toHaveLength(3));
    expect(queries[2]?.page).toBe(0);
    expect(queries[2]?.context.record.id).toBe(2);
  });
});
