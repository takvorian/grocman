import { computed, shallowRef, watch, type ComputedRef } from 'vue';

/** The place of a cell on the page: row `HEADER_ROW` holds the heads, column `SELECT_COLUMN` the check boxes. */
export interface CellPosition {
  row: number;
  column: number;
}
export const HEADER_ROW = -1;
export const SELECT_COLUMN = 0;

const HEAD = Symbol('head');
const CHECK = Symbol('check');

/** A cell by its record and its field, whatever stands around it; `HEAD`: the heads, `CHECK`: the check boxes. */
interface ChosenCell {
  row: number | typeof HEAD;
  column: string | typeof CHECK;
}

export interface ActiveCell {
  /** Where the cell the user chose stands now; `undefined`: none, or its row or column has left the page. */
  readonly chosen: ComputedRef<CellPosition | undefined>;
  /** The one place the Tab key reaches: the chosen cell, or the place to begin at. */
  readonly tabStop: ComputedRef<CellPosition>;
  /** Chooses the cell at a place; a place outside the table is the nearest one inside. */
  readonly choose: (position: CellPosition) => void;
}

/**
 * W06.1, W06.4: the active cell belongs to its row and column by their keys: rows that arrive above it, another order
 * or another choice of columns move it with them. Once its row or column has left the page there is none, and the cell
 * that then stands in its place takes no input until the user goes there.
 */
export function useActiveCell(rowKeys: () => readonly number[], columnKeys: () => readonly string[]): ActiveCell {
  const cell = shallowRef<ChosenCell>();
  const last = shallowRef<CellPosition>({ row: 0, column: 1 });

  function inside({ row, column }: CellPosition): CellPosition {
    return { row: Math.max(HEADER_ROW, Math.min(row, rowKeys().length - 1)),
      column: Math.max(SELECT_COLUMN, Math.min(column, columnKeys().length)) };
  }

  const chosen = computed(() => {
    if (cell.value === undefined) {
      return undefined;
    }
    const { row, column } = cell.value;
    const position = { row: row === HEAD ? HEADER_ROW : rowKeys().indexOf(row),
      column: column === CHECK ? SELECT_COLUMN : columnKeys().indexOf(column) + 1 };
    const isGone = (row !== HEAD && position.row < 0) || (column !== CHECK && position.column === SELECT_COLUMN);
    return isGone ? undefined : position;
  });
  // at once: a row that comes back later is not chosen again
  watch(chosen, (now, before) => {
    if (now === undefined) {
      cell.value = undefined;
      last.value = before ?? last.value;
    }
  }, { flush: 'sync' });

  return {
    chosen,
    tabStop: computed(() => chosen.value ?? inside(last.value)),
    choose(position) {
      const { row, column } = inside(position);
      cell.value = { row: rowKeys()[row] ?? HEAD, column: columnKeys()[column - 1] ?? CHECK };
    },
  };
}
