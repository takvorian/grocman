import { describe, expect, it } from 'vitest';
import { textKey } from '@/shared/i18n';
import { cellText, listColumns, type ListColumn } from './columns';
import { booleanFilter, choiceFilter, dateRangeFilter, restoreFilterValue, textFilter } from './filters';
import { containsText, pageLocally } from './localPage';
import { useListView, type ListQuery } from './useListView';
import { decodeView, encodeView } from './viewState';

interface Row {
  name: string;
  amount: number | null;
}

const COLUMNS: ListColumn<Row>[] = [
  { key: 'name', label: textKey('web.list.all'), value: (row) => row.name, sortField: 'name' },
  { key: 'amount', label: textKey('web.list.all'), type: 'number', value: (row) => row.amount, sortField: 'amount' },
];
const ROWS: Row[] = [
  { name: 'Äpfel', amount: 10 }, { name: 'birnen', amount: 2 }, { name: 'Zitronen', amount: null },
  { name: 'apfelmus', amount: 2.5 },
];

function query(overrides: Partial<ListQuery<Record<string, never>>> = {}): ListQuery<Record<string, never>> {
  return { page: 0, size: 10, sort: [], search: '', filters: {}, context: undefined, exporting: false,
    ...overrides };
}

describe('list helpers (W00.6, Q-UX-2)', () => {
  it('W00.6: lists the API returns whole are searched, sorted and paged in the browser like on the server', () => {
    const names = (page: { content: Row[] }) => page.content.map((row) => row.name);
    expect(names(pageLocally(ROWS, query({ sort: ['name,asc'] }), { columns: COLUMNS }, 'de')))
      .toEqual(['Äpfel', 'apfelmus', 'birnen', 'Zitronen']);
    expect(names(pageLocally(ROWS, query({ sort: ['amount,desc'] }), { columns: COLUMNS })))
      .toEqual(['Äpfel', 'apfelmus', 'birnen', 'Zitronen']);
    expect(names(pageLocally(ROWS, query({ sort: ['amount,asc'] }), { columns: COLUMNS })))
      .toEqual(['Zitronen', 'birnen', 'apfelmus', 'Äpfel']);
    const searched = pageLocally(ROWS, query({ search: 'APF' }), { columns: COLUMNS });
    expect(names(searched)).toEqual(['apfelmus']);
    expect(searched.totalElements).toBe(1);
    const paged = pageLocally(ROWS, query({ page: 1, size: 2 }), { columns: COLUMNS,
      passes: (row) => row.name !== 'birnen' });
    expect(paged).toEqual({ content: [ROWS[3]], page: 1, size: 2, totalElements: 3 });
    expect(names(pageLocally(ROWS, query({ search: 'x' }), { columns: COLUMNS, matches: () => true }))).toHaveLength(4);
  });

  it('W00.6: without a sort the rows keep the order of the server, also with a column that cannot be sorted', () => {
    const columns: ListColumn<Row>[] = [...COLUMNS,
      { key: 'fixed', label: textKey('web.list.all'), value: (row) => row.amount === null }];
    expect(pageLocally(ROWS, query(), { columns }).content).toEqual(ROWS);
  });

  it('W00.6: cells are formatted by their type; empty is empty', () => {
    const format = { number: (value: unknown) => `n${String(value)}`, price: () => 'p', date: () => 'd',
      dateTime: () => 'dt', yes: 'Y', no: 'N' };
    expect(cellText(COLUMNS[1] as ListColumn<Row>, { name: 'a', amount: 2 }, format)).toBe('n2');
    expect(cellText(COLUMNS[1] as ListColumn<Row>, { name: 'a', amount: null }, format)).toBe('');
    const typed = (type: ListColumn<Row>['type'], value: unknown): string => cellText(
      { key: 'x', label: textKey('web.list.all'), type, value: () => value as string }, ROWS[0] as Row, format);
    expect([typed('price', 1), typed('date', '2026-01-01'), typed('dateTime', 'x'), typed('boolean', true),
      typed('boolean', false), typed(undefined, 'text')]).toEqual(['p', 'd', 'dt', 'Y', 'N', 'text']);
  });

  it('Q-UX-2: remembered filter values are kept only while they fit the filter', () => {
    expect(restoreFilterValue(textFilter(textKey('web.list.all'), 3), 'abcd')).toBeUndefined();
    expect(restoreFilterValue(textFilter(textKey('web.list.all')), 'abc')).toBe('abc');
    const choice = choiceFilter(textKey('web.list.all'), () => [{ value: 'a', label: 'A' }]);
    expect(restoreFilterValue(choice, 'a')).toBe('a');
    expect(restoreFilterValue(choice, 'b')).toBeUndefined();
    expect(restoreFilterValue(choiceFilter(textKey('web.list.all'), () => []), 'b')).toBe('b');
    const yesNo = booleanFilter(textKey('web.list.all'), { yes: textKey('web.list.yes'), no: textKey('web.list.no') });
    expect(restoreFilterValue(yesNo, false)).toBe(false);
    expect(restoreFilterValue(yesNo, 'false')).toBeUndefined();
    const range = dateRangeFilter(textKey('web.list.all'));
    expect(restoreFilterValue(range, { from: '2026-01-01', to: '' })).toEqual({ from: '2026-01-01', to: '' });
    expect(restoreFilterValue(range, null)).toBeUndefined();
    expect(restoreFilterValue(range, { from: 1, to: '' })).toBeUndefined();
  });

  it('Q-UX-2: the stored form is small and reads back what it wrote', () => {
    const view = { sort: { field: 'amount', direction: 'desc' as const }, size: 50, columns: { amount: false },
      filters: {} };
    const stored = encodeView(view);
    expect(stored).toEqual({ sort: 'amount,desc', size: 50, columns: { amount: false } });
    expect(decodeView(stored, { columns: COLUMNS, filters: {}, pageSizes: [25, 50] })).toEqual(view);
    expect(encodeView({ columns: {}, filters: {} })).toEqual({});
    expect(decodeView('not an object', { columns: COLUMNS, filters: {}, pageSizes: [25] }))
      .toEqual({ sort: undefined, size: undefined, columns: {}, filters: {} });
  });

  it('W00.6: a sort field must be one the columns declare (checked by type, never at runtime)', () => {
    const declared = listColumns<Row>()([
      { key: 'name', label: textKey('web.list.all'), value: (row) => row.name, sortField: 'name' },
      { key: 'amount', label: textKey('web.list.all'), value: (row) => row.amount },
    ]);
    const options = (sort: 'name') => ({ viewKey: 'test.list', title: textKey('web.list.all'), columns: declared,
      rowKey: (row: Row) => row.name, load: () => Promise.resolve({ content: [], page: 0, size: 25, totalElements: 0 }),
      defaultSort: { field: sort, direction: 'asc' as const } });
    const typeOnly = (): void => {
      useListView(options('name'));
      // @ts-expect-error -- `amount` is no sort field of these columns
      useListView({ ...options('name'), defaultSort: { field: 'amount', direction: 'asc' } }).sortBy('name');
      // @ts-expect-error -- `price` is no sort field of these columns
      useListView(options('name')).sortBy('price');
    };
    expect(typeOnly).toBeTypeOf('function');
  });
});

describe('searching a list the API returns whole (W00.6, W08.4)', () => {
  it('W08.4: ignores case and accents like the server; "ß" is "ss"', () => {
    expect(containsText('Émaillierte Schüssel', 'EMAIL')).toBe(true);
    expect(containsText('Maßkrug', 'mass')).toBe(true);
    expect(containsText('Bügelglas', 'glass')).toBe(false);
  });
});
