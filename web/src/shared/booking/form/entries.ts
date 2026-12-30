import { computed, watch, type ComputedRef } from 'vue';
import { api, call, type StockAmountResponse, type StockEntryResponse } from '@/api';
import { useReading, type Reading } from '@/shared/composables/useReading';
import type { ValidationMessage } from '@/shared/form';
import { textKey, type TextKey } from '@/shared/i18n';
import { loadAllPages } from '@/shared/list';
import { useStockRevision } from '../stockRevision';

/** An entry in `<EntryChoice>`; `taken` and `rest` as the preview of the server says. */
export interface EntryOption {
  readonly entry: StockEntryResponse;
  readonly taken?: StockAmountResponse | undefined;
  readonly rest?: StockAmountResponse | undefined;
}

/**
 * FM-S-1: the entries in stock of a product, in every state, in the order of the server (by due date). They are read again
 * whenever the stock changed (`useStockRevision`), so a form never does that itself.
 */
export function useProductEntries(productId: () => number | undefined): Reading<readonly StockEntryResponse[]> {
  const read = useReading(async (signal) => {
    const id = productId();
    return { id, entries: id === undefined ? [] : await loadAllPages((paging) =>
      call(api.listStockEntries({ query: { ...paging, productId: id }, signal }))) };
  });
  watch([productId, useStockRevision()], () => void read.load(), { immediate: true });
  return { ...read, value: computed(() => (read.value.value?.id === productId() ? read.value.value?.entries : undefined)) };
}

/**
 * The entries to choose from: those of a preview first, in the order in which the server would use them (FM-S-4), then the
 * others, which it would not take from (another state). Never sorted here.
 */
export function useEntryOptions(preview: () => readonly EntryOption[], entries: () => readonly StockEntryResponse[] | undefined):
  ComputedRef<readonly EntryOption[]> {
  return computed(() => {
    const first = preview();
    const named = new Set(first.map(({ entry }) => entry.id));
    return [...first, ...(entries() ?? []).filter(({ id }) => !named.has(id)).map((entry) => ({ entry }))];
  });
}

/** Which entries a booking type can be about (only unopened ones can be opened), and what is said of a chosen one that is none any more. */
export interface UsableEntries {
  readonly is: (entry: StockEntryResponse) => boolean;
  readonly otherwise: TextKey;
}

/**
 * Rule of an entry field (`''`: none chosen): the entry is still in stock, as far as the entries have been read. What was sent
 * without an answer is repeated as it was (`isRepeat`), even if it used the entry up.
 */
export function stillInStock(entries: () => readonly StockEntryResponse[] | undefined, isRepeat: () => boolean, usable?: UsableEntries):
  (value: unknown) => ValidationMessage | undefined {
  return (value) => {
    const known = entries();
    if (value === '' || isRepeat() || known === undefined) {
      return undefined;
    }
    const chosen = known.find(({ id }) => String(id) === value);
    if (chosen === undefined) {
      return { code: 'UNAVAILABLE', key: textKey('web.booking.entry.gone') };
    }
    return usable === undefined || usable.is(chosen) ? undefined : { code: 'NOT_USABLE', key: usable.otherwise };
  };
}
