import { describe, expect, it, vi } from 'vitest';
import { nextTick, shallowRef } from 'vue';
import { ApiError } from '@/api';
import { textKey } from '@/shared/i18n';
import { setUpApp, withSetup } from '@/test/app';
import { testUser } from '@/test/fakeServer';
import { booleanFilter, choiceFilter, multiChoiceFilter, recordFilter, textFilter } from './filters';
import { presetOf, type PresetQuery, type PresetSource } from './preset';
import { useListView, type ListQuery } from './useListView';
import { flushViewSaves } from './viewMemory';

const LABEL = textKey('web.list.all');
const options = (...values: string[]) => () => values.map((value) => ({ value, label: value }));
const FILTERS = {
  status: multiChoiceFilter(LABEL, options('A', 'B')), place: choiceFilter(LABEL, options('1', '2')), name: textFilter(LABEL),
  flag: booleanFilter(LABEL, { yes: LABEL, no: LABEL }),
};
const PATH = 'test.preset';

function recorded(first: PresetQuery, stored?: Record<string, unknown>, refuse = (): boolean => false) {
  const { server } = setUpApp({ user: testUser() });
  if (stored !== undefined) {
    server.views.set(PATH, { version: 1, content: stored });
  }
  const queries: ListQuery<typeof FILTERS>[] = [];
  const query = shallowRef(first);
  const list = withSetup(() => useListView({
    viewKey: PATH, title: LABEL, search: LABEL, filters: FILTERS, rowKey: (row: { id: number }) => row.id, preset: () => query.value,
    columns: [{ key: 'id', label: LABEL, value: (row) => row.id, sortField: 'id' }],
    load(asked) {
      queries.push(asked);
      return refuse() ? Promise.reject(new ApiError(400, 'VALIDATION_FAILED', 'No.'))
        : Promise.resolve({ content: [{ id: asked.page }], page: asked.page, size: asked.size, totalElements: 1000 });
    },
  }));
  const ask = async (next: PresetQuery): Promise<void> => {
    query.value = next;
    await nextTick();
    await vi.waitFor(() => expect(list.loading.value).toBe(false));
  };
  return { server, list, queries, ask, ready: () => vi.waitFor(() => expect(list.status.value).toBe('ready')) };
}

describe('filters from the address (W02.1, Q-UX-2)', () => {
  it('W02.1: reads the filters by their keys and the search; what does not fit is left out', () => {
    expect(presetOf({ status: ['B', 'X', null], place: '2', name: 'n', search: 'Milk', other: '1' }, FILTERS, true))
      .toEqual({ filters: { status: ['B'], place: '2', name: 'n' }, search: 'Milk' });
    expect(presetOf({ status: 'A' }, FILTERS, true)).toEqual({ filters: { status: ['A'] }, search: '' });
    expect(presetOf({ status: 'X', place: '9', flag: 'true', name: null }, FILTERS, true)).toBeUndefined();
    expect(presetOf({ search: 'Milk' }, FILTERS, false)).toBeUndefined();
    expect(presetOf({ search: 'x'.repeat(200) }, FILTERS, true)?.search).toHaveLength(100);
  });

  it('W02.1, Q-UX-2: they replace the remembered filters without changing them; the rest of the view stays', async () => {
    const own = { place: '1', flag: true };
    const { server, list, queries, ready } = recorded({ status: 'A', search: 'Milk' }, { sort: 'id,desc', size: 50, filters: own });
    expect(list.presetActive.value).toBe(true);
    await ready();
    expect(queries).toHaveLength(1);
    expect(queries[0]).toMatchObject({ sort: ['id,desc'], size: 50, search: 'Milk',
      filters: { status: ['A'], place: '', name: '', flag: null } });
    list.setFilter('place', '2');
    list.sortBy('id');
    await flushViewSaves();
    expect(server.views.get(PATH)?.content).toEqual({ sort: 'id,asc', size: 50, filters: own });
    list.resetFilters();
    await flushViewSaves();
    expect(server.views.get(PATH)?.content).toMatchObject({ filters: own });
  });

  it('W02.1: without them the own filters are back, those chosen on the page too', async () => {
    const { list, queries, ask, ready, server } = recorded({}, { filters: { place: '1' } });
    await ready();
    expect(list.presetActive.value).toBe(false);
    list.setFilter('flag', false);
    await ask({ status: 'B' });
    expect(queries.at(-1)?.filters).toEqual({ status: ['B'], place: '', name: '', flag: null });
    await ask({ status: 'A' });
    expect(queries.at(-1)?.filters.status).toEqual(['A']);
    await ask({});
    expect(list.presetActive.value).toBe(false);
    expect(queries.at(-1)?.filters).toEqual({ status: [], place: '1', name: '', flag: false });
    const count = queries.length;
    await ask({ other: 'x' }); // nothing for this list
    expect(queries).toHaveLength(count);
    await flushViewSaves();
    expect(server.views.get(PATH)?.content).toEqual({ filters: { place: '1', flag: false } });
  });

  it('W02.1: an address that changes before the remembered view has come loads once, with what it asks for last', async () => {
    const { queries, ask, ready } = recorded({ status: 'A' }, { filters: { place: '1' } });
    await ask({});
    await ready();
    expect(queries.map(({ filters }) => [filters.status, filters.place])).toEqual([[[], '1']]);
  });

  it('W02.1: filters of an address start at the first page, and a refusal of them is no fault of the remembered view', async () => {
    let isRefused = false;
    const { list, queries, ask, ready, server } = recorded({}, { sort: 'id,desc' }, () => isRefused);
    await ready();
    list.setPage(3);
    await vi.waitFor(() => expect(queries.at(-1)?.page).toBe(3));
    await ask({ status: 'A' });
    expect(queries.at(-1)?.page).toBe(0);
    isRefused = true;
    await ask({ status: 'B' });
    expect(list.status.value).toBe('error');
    await flushViewSaves();
    expect(server.views.get(PATH)?.content).toMatchObject({ sort: 'id,desc' });
  });

  it('W02.1: own filters that are refused when they come back fall back to the default', async () => {
    let refusals = 0;
    const { queries, ask, ready } = recorded({ status: 'A' }, { filters: { place: '1' } }, () => {
      refusals -= 1;
      return refusals >= 0;
    });
    await ready();
    refusals = 1;
    await ask({});
    await vi.waitFor(() => expect(queries.slice(-2).map(({ filters }) => filters.place)).toEqual(['1', '']));
  });

  it('Q-UX-2: a refused remembered order falls back to the default and keeps the filters of the address', async () => {
    let refusals = 1;
    const { queries, ready } = recorded({ status: 'A' }, { sort: 'id,desc' }, () => {
      refusals -= 1;
      return refusals >= 0;
    });
    await ready();
    expect(queries.map(({ sort, filters }) => [sort, filters.status])).toEqual([[['id,desc'], ['A']], [[], ['A']]]);
  });
});

describe('records and names in the address (W21.1, W04.6, D63)', () => {
  const NAMES = { product: 'productId', place: 'locationId' };

  function journal(first: PresetSource, { stored = {}, mayChoose = false }: { stored?: Record<string, unknown>; mayChoose?: boolean } = {}) {
    const { server } = setUpApp({ user: testUser() });
    server.views.set(PATH, { version: 1, content: { filters: stored } });
    const source = shallowRef(first);
    const places = shallowRef<readonly { value: string; label: string }[]>([]);
    const isDated = shallowRef(true);
    const choosable = (): boolean => mayChoose;
    const definitions = {
      product: { ...recordFilter(LABEL, { search: () => Promise.reject(new Error('not asked')), nameOf: (id) => Promise.resolve(id) }), choosable },
      place: { ...choiceFilter(LABEL, () => places.value), choosable }, kind: multiChoiceFilter(LABEL, options('A', 'B')),
      name: { ...textFilter(LABEL), offered: () => isDated.value },
    };
    const queries: ListQuery<typeof definitions>[] = [];
    const list = withSetup(() => useListView({
      viewKey: PATH, title: LABEL, filters: definitions, rowKey: (row: { id: number }) => row.id, preset: () => source.value,
      presetNames: NAMES, columns: [{ key: 'id', label: LABEL, value: (row) => row.id, sortField: 'id' }],
      load(asked) {
        queries.push(asked);
        return Promise.resolve({ content: [{ id: 1 }], page: 0, size: asked.size, totalElements: 1 });
      },
    }));
    const settled = (): Promise<void> => vi.waitFor(() => {
      expect(list.status.value).toBe('ready');
      expect(list.loading.value).toBe(false);
    });
    return { server, list, queries, source, places, isDated, definitions, settled };
  }

  it('W04.6: a filter with a name in the address is found by it alone, the others by their keys', () => {
    const { definitions } = journal({});
    expect(presetOf({ productId: '7', locationId: '3', kind: 'A' }, definitions, false, NAMES))
      .toEqual({ filters: { product: '7', place: '3', kind: ['A'] }, search: '' });
    expect(presetOf({ product: '7', place: '3' }, definitions, false, NAMES)).toBeUndefined();
  });

  it.each([true, false])('W04.6: what is no id of a record presets nothing (choosable: %s)', (mayChoose) => {
    const { definitions } = journal({}, { mayChoose });
    expect(presetOf({ productId: '0x7', locationId: '0' }, definitions, false, NAMES)).toBeUndefined();
  });

  it('D63: records that cannot be chosen narrow the list and stay when other filters or the choices change', async () => {
    const { list, queries, places, settled } = journal({ productId: '7', locationId: '3' });
    await settled();
    expect(queries.map(({ filters }) => [filters.product, filters.place])).toEqual([['7', '3']]);
    list.setFilter('kind', ['B']);
    places.value = [{ value: '1', label: 'left over from before' }];
    await nextTick();
    await settled();
    expect(queries.at(-1)?.filters).toMatchObject({ product: '7', place: '3', kind: ['B'] });
    list.setFilter('place', '');
    await settled();
    expect(queries.at(-1)?.filters).toMatchObject({ product: '7', place: '' });
  });

  it('W04.6: a record that can be chosen but is not among the choices goes once they are there', async () => {
    const { queries, places, settled } = journal({ locationId: '3' }, { mayChoose: true });
    await settled();
    expect(queries.at(-1)?.filters.place).toBe('3');
    places.value = [{ value: '1', label: 'x' }];
    await nextTick();
    await settled();
    expect(queries.at(-1)?.filters.place).toBe('');
  });

  it('FM-BK-4: an address that shows something else than filters sets none, and the own ones wait unchanged', async () => {
    const stored = { product: '7', name: 'Milk' };
    const { server, list, queries, source, isDated, settled } = journal('unfiltered', { stored });
    isDated.value = false; // that filter does not fit what is shown
    await settled();
    expect(list.presetActive.value).toBe(true);
    expect(queries.map(({ filters }) => filters)).toEqual([{ product: '', place: '', kind: [], name: '' }]);
    list.sortBy('id');
    await flushViewSaves();
    expect(server.views.get(PATH)?.content).toEqual({ sort: 'id,asc', filters: stored });
    isDated.value = true;
    source.value = {};
    await nextTick();
    await settled();
    expect(queries.at(-1)?.filters).toMatchObject(stored);
  });

  it('W21.1: a control with typed text starts anew when the address brings other filters', async () => {
    const { list, source, settled } = journal({ productId: '7' });
    await settled();
    const before = list.filterResets.value;
    source.value = { productId: '8' };
    await nextTick();
    expect(list.filterResets.value).toBe(before + 1);
  });
});
