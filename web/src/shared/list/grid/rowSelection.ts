import { computed, ref, watch, type ComputedRef, type Ref } from 'vue';

/** W06.3: the rows a field is set for. Only rows on the page can be selected, so nothing changes out of sight. */
export interface RowSelection {
  readonly ids: Readonly<Ref<ReadonlySet<number>>>;
  readonly all: ComputedRef<boolean>;
  /** Selects the row at an index or takes it out; `range`: all rows from the one chosen before to this one alike. */
  toggle(index: number, range?: boolean): void;
  toggleAll(): void;
  clear(): void;
}

export function useRowSelection(shown: () => readonly number[]): RowSelection {
  const ids = ref<ReadonlySet<number>>(new Set());
  /** The row chosen last, where a range begins. */
  let anchor: number | undefined;

  const all = computed(() => shown().length > 0 && shown().every((id) => ids.value.has(id)));

  watch(shown, (now) => {
    const kept = now.filter((id) => ids.value.has(id));
    if (kept.length < ids.value.size) {
      ids.value = new Set(kept);
    }
    anchor = now.find((id) => id === anchor);
  });

  return {
    ids,
    all,
    toggle(index, range = false) {
      const rows = shown();
      const id = rows[index];
      if (id === undefined) {
        return;
      }
      const start = range && anchor !== undefined ? rows.indexOf(anchor) : index;
      const from = start < 0 ? index : start;
      const next = new Set(ids.value);
      const select = !next.has(id);
      rows.slice(Math.min(from, index), Math.max(from, index) + 1)
        .forEach((row) => (select ? next.add(row) : next.delete(row)));
      ids.value = next;
      anchor = id;
    },
    toggleAll() {
      ids.value = new Set(all.value ? [] : shown());
    },
    clear() {
      ids.value = new Set();
    },
  };
}
