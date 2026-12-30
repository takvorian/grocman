import { computed, shallowRef, watch, type ComputedRef, type Ref } from 'vue';

type RowKey = string | number;

/**
 * W03.4, W03.8: the rows of a list the user has marked for an action on several of them (`canMark` of `useListView`). Only
 * rows of the page shown can be marked, rows of a folded one included, so that nothing happens out of sight: a mark goes with
 * its row when another page, filter or answer no longer has it, and does not come back with it.
 */
export interface RowMarks<Row> {
  /** The marked rows, in the order of the list; those below a row (`subRows`) after it. */
  readonly rows: ComputedRef<readonly Row[]>;
  /** Every row of the page is marked; the rows below them have marks of their own. */
  readonly all: ComputedRef<boolean>;
  isMarked(row: Row): boolean;
  setMarked(row: Row, marked: boolean): void;
  /** Marks every row of the page, or takes away these marks. */
  setAll(marked: boolean): void;
  clear(): void;
}

export interface RowMarksOptions<Row> {
  rowKey(row: Row): RowKey;
  subRows?(row: Row): readonly Row[];
}

export function useRowMarks<Row>(shown: Readonly<Ref<readonly Row[]>>, options: RowMarksOptions<Row>): RowMarks<Row> {
  const keys = shallowRef<ReadonlySet<RowKey>>(new Set());
  const everyRow = computed(() => shown.value.flatMap((row) => [row, ...options.subRows?.(row) ?? []]));
  const isMarked = (row: Row): boolean => keys.value.has(options.rowKey(row));

  function set(rows: readonly Row[], marked: boolean): void {
    const next = new Set(keys.value);
    rows.map((row) => options.rowKey(row)).forEach((key) => (marked ? next.add(key) : next.delete(key)));
    keys.value = next;
  }

  // at once: a row that left and came back within one update must not find its mark again
  watch(everyRow, (rows) => {
    keys.value = new Set(rows.filter(isMarked).map((row) => options.rowKey(row)));
  }, { flush: 'sync' });

  return {
    rows: computed(() => everyRow.value.filter(isMarked)),
    all: computed(() => shown.value.length > 0 && shown.value.every(isMarked)),
    isMarked,
    setMarked: (row, marked) => set([row], marked),
    setAll: (marked) => set(shown.value, marked),
    clear() {
      keys.value = new Set();
    },
  };
}
