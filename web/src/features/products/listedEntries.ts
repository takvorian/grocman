import { ref, watch, type Ref } from 'vue';

export interface ListedEntries {
  /** What the list has read last without filters; `undefined`: not known (any more). */
  readonly listed: Ref<number | undefined>;
  /** The list has been answered: only an answer without filters tells how many entries there are. */
  readonly counted: (entries: number, isFiltered: boolean) => void;
}

/**
 * W04.1: someone else has booked if the list in a tab has another number than the tab shows: what the number is taken from is read again
 * (`readAgain`), once for each answer of the list.
 *
 * @param shown the number of the tab; `undefined` while it is read (again)
 */
export function useListedEntries(shown: () => number | undefined, readAgain: () => void): ListedEntries {
  const listed = ref<number>();
  let isCompared = false;
  watch([listed, shown], ([entries, number]) => {
    if (entries !== undefined && number !== undefined && entries !== number && !isCompared) {
      isCompared = true;
      readAgain();
    }
  });
  return { listed, counted(entries, isFiltered) {
    if (!isFiltered) {
      listed.value = entries;
      isCompared = false;
    }
  } };
}
