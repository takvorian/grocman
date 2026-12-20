import { describe, expect, it, vi } from 'vitest';
import { ref } from 'vue';
import { textKey } from '@/shared/i18n';
import { setUpApp, withSetup } from '@/test/app';
import { testUser } from '@/test/fakeServer';
import type { ListColumn } from './columns';
import { useListView, type ListQuery } from './useListView';

interface Row {
  id: number;
  name: string;
}

const VIEW_PATH = '/api/v1/me/views/test.runtime';
const NAME: ListColumn<Row> = { key: 'name', label: textKey('web.list.all'), value: (row) => row.name,
  sortField: 'name', hideable: false };
const custom = (key: string): ListColumn<Row> => ({ key, label: textKey('web.list.all'), value: () => key,
  sortField: key });

describe('useListView without a page (W00.6, Q-UX-2)', () => {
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
});
