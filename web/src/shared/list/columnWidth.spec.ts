import { screen, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { defineComponent, h, type Component } from 'vue';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { renderApp } from '@/test/app';
import { onPage } from '@/test/events';
import { testUser } from '@/test/fakeServer';
import { listColumns, type ColumnType } from './columns';
import DataTable from './DataTable.vue';
import { useListView } from './useListView';

const WIDTH = { min: 4, max: 10 };
const ROW = { id: 1, name: 'One', note: 'Long text', amount: '1,000 g', number: 2.5, price: 1.25,
  date: '2026-12-18', dateTime: '2026-12-18T10:00:00Z' };
type Row = typeof ROW;
const VALUE_TYPES: ColumnType[] = ['number', 'price', 'date', 'dateTime'];

/** The cells of one row by column key, in a list with or without `compact`. */
async function renderList(compact?: boolean) {
  const label = textKey('web.form.save');
  const columns = listColumns<Row>()([
    { key: 'name', label, value: (row) => row.name, hideable: false },
    { key: 'note', label, value: (row) => row.note, width: WIDTH },
    { key: 'amount', label, value: (row) => row.amount, singleLine: true, width: WIDTH },
    ...VALUE_TYPES.map((type) => ({ key: type, label, type, value: (row: Row) => row[type as keyof Row],
      width: WIDTH })),
  ]);
  const component = defineComponent({
    setup() {
      const list = useListView({ viewKey: 'test.widths', title: textKey('web.list.exportCsv'), columns, compact,
        rowKey: (row: Row) => row.id,
        load: () => Promise.resolve({ content: [ROW], page: 0, size: 25, totalElements: 1 }) });
      // the generic component as a plain one: this test only needs its rendering
      return () => h(DataTable as Component, { list });
    },
  });
  await renderApp('/widths', { user: testUser(),
    features: [defineFeature({ name: 'widths', routes: [{ path: 'widths', name: 'widths', component }] })] });
  await onPage(() => screen.queryByRole('rowheader', { name: 'One' }));
  const table = screen.getByRole('table');
  const cells = [...within(table).getAllByRole('row')[1]!.children].map((cell) => cell.firstElementChild as HTMLElement);
  return { table, cells: Object.fromEntries(columns.map((column, index) => [column.key, cells[index]!])) };
}

describe('the width of columns (Q-UX-1)', () => {
  it('Q-UX-1: a list is compact only when it says so', async () => {
    expect((await renderList()).table).not.toHaveClass('data-table__table--compact');
  });

  it('Q-UX-1: a compact list is marked as such', async () => {
    expect((await renderList(true)).table).toHaveClass('data-table__table--compact');
  });

  it('Q-UX-1: `width` limits only the text columns that declare it', async () => {
    const { cells } = await renderList();
    expect(cells.note).toHaveClass('data-table__content--limited');
    expect(cells.note!.style.cssText).toBe('min-width: 4rem; max-width: 10rem;');
    expect(cells.name).not.toHaveClass('data-table__content--limited');
    expect(cells.name!.style.cssText).toBe('');
  });

  it('N4, Q-UX-1: numbers, prices, dates and amounts stay on one line, whatever width is declared', async () => {
    const { cells } = await renderList();
    for (const key of ['amount', ...VALUE_TYPES]) {
      expect(cells[key]).toHaveClass('data-table__content--single-line');
      expect(cells[key]).not.toHaveClass('data-table__content--limited');
      expect(cells[key]!.style.cssText).toBe('');
    }
    expect(cells.name).not.toHaveClass('data-table__content--single-line');
    expect(cells.note).not.toHaveClass('data-table__content--single-line');
  });
});
