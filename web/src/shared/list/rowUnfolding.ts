import { computed, onScopeDispose, shallowRef, watch, type ComputedRef } from 'vue';
import { isApiError } from '@/api';
import type { FilterDefinitions } from './filters';
import type { ListView, SubRowsOnDemand } from './useListView';

type RowKey = string | number;

/** A row as the table draws it: one of the page, or one below such a row (`subRows`) while that is unfolded. */
export interface TableLine<Row> {
  row: Row;
  key: RowKey;
  isSubRow: boolean;
  /** Something unfolds below it. */
  unfolds: boolean;
  isUnfolded: boolean;
  /** The rows below it (`subRowsOnDemand`) are being read, or could not be. */
  below?: 'loading' | 'failed' | undefined;
}

export interface RowUnfolding<Row> {
  readonly lines: ComputedRef<readonly TableLine<Row>[]>;
  toggle(line: TableLine<Row>): Promise<void>;
  /** Reads the rows below a row again after a failure. */
  retry(line: TableLine<Row>): Promise<void>;
}

/** What is known of the rows below one row. */
interface Below<Row> {
  rows: readonly Row[];
  state?: 'loading' | 'failed';
}

/** W21.3: the rows below the unfolded rows, read one row at a time; only the latest reading of a row counts. */
function useRowsBelow<Row>(source: SubRowsOnDemand<Row>) {
  const known = shallowRef<ReadonlyMap<RowKey, Below<Row>>>(new Map());
  const readings = new Map<RowKey, AbortController>();
  onScopeDispose(() => readings.forEach((reading) => reading.abort()));

  function set(key: RowKey, below: Below<Row> | undefined): void {
    const next = new Map(known.value);
    if (below === undefined) {
      next.delete(key);
    } else {
      next.set(key, below);
    }
    known.value = next;
  }

  function forget(key: RowKey): void {
    readings.get(key)?.abort();
    readings.delete(key);
    set(key, undefined);
  }

  /** What was read before stays until the answer is there. */
  async function read(key: RowKey, row: Row): Promise<void> {
    readings.get(key)?.abort();
    const own = new AbortController();
    readings.set(key, own);
    const before = known.value.get(key)?.rows ?? [];
    if (before.length === 0) {
      set(key, { rows: [], state: 'loading' });
    }
    try {
      const rows = await source.load(row, own.signal);
      if (readings.get(key) === own) {
        set(key, { rows });
      }
    } catch (error) {
      if (readings.get(key) !== own) {
        return;
      }
      set(key, { rows: [], state: 'failed' });
      if (!isApiError(error)) {
        throw error;
      }
    }
  }

  return { known, read, forget };
}

/**
 * W03.2: which rows of a table are unfolded. A row stays so by its key when the list reads again or comes back to its page;
 * it is not remembered for the next visit.
 */
export function useRowUnfolding<Row, F extends FilterDefinitions, S extends string, C>(list: ListView<Row, F, S, C>):
  RowUnfolding<Row> {
  const unfolded = shallowRef<ReadonlySet<RowKey>>(new Set());
  const { rowKey, subRowsOnDemand: onDemand } = list.options;
  const demanded = onDemand === undefined ? undefined : useRowsBelow(onDemand);
  const line = (row: Row, isSubRow: boolean, unfolds: boolean): TableLine<Row> => {
    const key = rowKey(row);
    return { row, key, isSubRow, unfolds, isUnfolded: unfolds && unfolded.value.has(key) };
  };

  function linesOf(row: Row): TableLine<Row>[] {
    const given = list.options.subRows?.(row) ?? [];
    const own = line(row, false, given.length > 0 || onDemand?.has(row) === true);
    if (!own.isUnfolded) {
      return [own];
    }
    const read = demanded?.known.value.get(own.key);
    return [{ ...own, below: read?.state }, ...(read?.rows ?? given).map((subRow) => line(subRow, true, false))];
  }

  if (demanded !== undefined && onDemand !== undefined) {
    watch(list.rows, async (rows) => {
      const shown = rows.filter((row) => unfolded.value.has(rowKey(row)) && onDemand.has(row));
      const keys = new Set(shown.map(rowKey));
      [...demanded.known.value.keys()].filter((key) => !keys.has(key)).forEach(demanded.forget);
      await Promise.all(shown.map((row) => demanded.read(rowKey(row), row)));
    });
  }

  return {
    lines: computed(() => list.rows.value.flatMap(linesOf)),
    async toggle({ key, row }) {
      const next = new Set(unfolded.value);
      const folds = next.delete(key);
      if (!folds) {
        next.add(key);
      }
      unfolded.value = next;
      if (folds) {
        demanded?.forget(key);
      } else {
        await demanded?.read(key, row);
      }
    },
    retry: async ({ key, row }) => demanded?.read(key, row),
  };
}
