import { computed, shallowRef, type ComputedRef } from 'vue';
import type { FilterDefinitions } from './filters';
import type { ListView } from './useListView';

/** A row as the table draws it: one of the page, or one below such a row (`subRows`) while that is unfolded. */
export interface TableLine<Row> {
  row: Row;
  key: string | number;
  isSubRow: boolean;
  /** Something unfolds below it. */
  unfolds: boolean;
  isUnfolded: boolean;
}

export interface RowUnfolding<Row> {
  readonly lines: ComputedRef<readonly TableLine<Row>[]>;
  toggle(key: string | number): void;
}

/**
 * W03.2: which rows of a table are unfolded. A row stays so by its key when the list reads again or comes back to its page;
 * it is not remembered for the next visit.
 */
export function useRowUnfolding<Row, F extends FilterDefinitions, S extends string, C>(list: ListView<Row, F, S, C>):
  RowUnfolding<Row> {
  const unfolded = shallowRef<ReadonlySet<string | number>>(new Set());
  const line = (row: Row, isSubRow: boolean, unfolds: boolean): TableLine<Row> => {
    const key = list.options.rowKey(row);
    return { row, key, isSubRow, unfolds, isUnfolded: unfolds && unfolded.value.has(key) };
  };
  return {
    lines: computed(() => list.rows.value.flatMap((row) => {
      const below = list.options.subRows?.(row) ?? [];
      const own = line(row, false, below.length > 0);
      return own.isUnfolded ? [own, ...below.map((subRow) => line(subRow, true, false))] : [own];
    })),
    toggle(key) {
      const next = new Set(unfolded.value);
      if (!next.delete(key)) {
        next.add(key);
      }
      unfolded.value = next;
    },
  };
}
