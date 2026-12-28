import { computed, shallowRef, type ComputedRef } from 'vue';
import { api, call } from '@/api';
import { useReading, type Reading } from '@/shared/composables/useReading';
import type { JournalTotals } from './journalApi';
import type { JournalParams } from './journalFilters';

export interface JournalSums {
  /** The sums of the rows shown; `undefined` while they are being read or belong to other filters. */
  readonly current: ComputedRef<JournalTotals | undefined>;
  readonly reading: Reading<unknown>;
  /** The list asks for rows with these filters: reads the sums with the same ones, unless they are known. */
  follow(params: JournalParams): void;
  /** The list shows the rows of these filters. */
  shown(params: JournalParams): void;
  /** The stock has changed: what is known counts no longer. */
  outdate(): void;
}

/** W21.1, FM-BK-18: the sums over all pages of the list, from the server; never those of one filter beside the rows of another. */
export function useJournalSums(): JournalSums {
  let asked: JournalParams | undefined;
  let askedKey: string | undefined;
  const rowsKey = shallowRef<string>();
  const reading = useReading(async (signal) => {
    const key = JSON.stringify(asked);
    return { key, totals: await call(api.getStockJournalTotals({ query: { ...asked }, signal })) };
  });
  return {
    reading,
    current: computed(() => {
      const read = reading.value.value;
      return !reading.loading.value && read?.key === rowsKey.value ? read?.totals : undefined;
    }),
    follow(params) {
      const key = JSON.stringify(params);
      if (key !== askedKey || reading.failed.value) {
        asked = params;
        askedKey = key;
        void reading.load();
      }
    },
    shown(params) {
      rowsKey.value = JSON.stringify(params);
    },
    outdate() {
      askedKey = undefined;
    },
  };
}
