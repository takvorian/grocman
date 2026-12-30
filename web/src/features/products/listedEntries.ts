import { ref, watch } from 'vue';
import { useStockRevision } from '@/shared/booking';

export interface ListedEntriesOptions {
  /** The number of the tab; `undefined` while it is read (again) or when it could not be read. */
  shown: () => number | undefined;
  /** What the number is taken from is being read: its answer is waited for. */
  isReading: () => boolean;
  /** Reads that again. The user has not asked for it, so its failure is no message of the whole page. */
  readAgain: () => void;
}

/**
 * W04.1, W04.6: someone else has booked if the list in a tab has another number than the tab shows: what the number is
 * taken from is read again, once for each answer of the list. So is a number that could not be read: the next answer
 * tries again. What the list has read before a change of the stock says nothing any more.
 *
 * @returns takes each answer of the list: only one without filters tells how many entries there are
 */
export function useListedEntries({ shown, isReading, readAgain }: ListedEntriesOptions):
(entries: number, isFiltered: boolean) => void {
  /** The last answer without filters that has not led to a reading. */
  const listed = ref<number>();
  watch(useStockRevision(), () => {
    listed.value = undefined;
  }, { flush: 'sync' });
  watch([listed, shown, isReading], () => {
    if (listed.value !== undefined && !isReading() && listed.value !== shown()) {
      listed.value = undefined;
      readAgain();
    }
  });
  return (entries, isFiltered) => {
    if (!isFiltered) {
      listed.value = entries;
    }
  };
}
