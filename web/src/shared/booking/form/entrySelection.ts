import { computed, shallowReactive, watch, type ComputedRef } from 'vue';
import type { ApiError, StockEntryResponse } from '@/api';
import { sameValues } from '@/shared/form/equality';
import type { ValidationMessage } from '@/shared/form';
import { textKey, type TextKey } from '@/shared/i18n';
import type { BookingForm } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';

/** What a form holds of the entries chosen; the fields have these names in every form. */
export interface EntrySelectionValues extends BookingHeadValues {
  /** Their ids, in the order of the list. */
  entryIds: string[];
  /** FM-BK-6: the versions the form has shown, by id; no input. They belong to the values, so that a repetition is the same request. */
  versions: Record<string, number>;
}

/** The entries of a request, each with the version the user has seen; `undefined` while one of them is not known. */
export function seenEntries({ entryIds, versions }: EntrySelectionValues): { stockEntryId: number; version: number }[] | undefined {
  const entries = entryIds.flatMap((id) => {
    const version = versions[id];
    return version === undefined ? [] : [{ stockEntryId: Number(id), version }];
  });
  return entries.length === entryIds.length ? entries : undefined;
}

/** The paths the server names the entries by (`entries[1].version`) are one field of the form. */
export const fieldOfEntries = (field: string): string => (/^entries(\[|$)/.test(field) ? 'entryIds' : field);

/** An entry in `<EntriesChoice>`, with what is to be said about it. */
export interface SelectableEntry {
  readonly value: string;
  readonly entry: StockEntryResponse;
  /** It cannot be chosen; one that is chosen can always be taken out again. */
  readonly disabled: boolean;
  /** Why it cannot be chosen, or does not go together with the others although it was chosen. */
  readonly reason?: TextKey;
  /** The server refused the last booking because this entry is not as it was shown. */
  readonly hasChanged: boolean;
}

export interface EntrySelection {
  readonly options: ComputedRef<readonly SelectableEntry[]>;
  /** Those chosen, as known last; one that is gone by now is among them until the user takes it out. */
  readonly chosen: ComputedRef<readonly StockEntryResponse[]>;
  /** There are two entries that go together, or something was chosen before. Else nothing can be booked. */
  readonly isPossible: ComputedRef<boolean>;
  /** Rule of `entryIds`: at least two, all in stock, all in the same state. */
  check(ids: unknown): ValidationMessage | undefined;
  /**
   * The booking was refused (`refused` of `useBookingForm`), or its preview: marks the entries whose version was not the present one.
   *
   * @param sent the ids in the order of the request; by default those chosen, which nobody can change while a booking is sent
   */
  refused(error: ApiError, sent?: readonly string[]): void;
}

const AT_LEAST = 2;
/** `entries[1].version`: the entry the server names. */
const STALE_ENTRY = /^entries\[(\d+)\]\.version$/;
const stateOf = ({ state }: StockEntryResponse): number | undefined => state?.id;
const refusal = (code: string, key: TextKey): ValidationMessage => ({ code, key });

/**
 * W20.3, FM-BK-14, D59: a booking about several entries of one product in one state. Every entry goes with the version the form shows; what
 * the form shows follows the stock (`known`), so an entry somebody else has changed is refused by the server (409), then read again, marked,
 * and the next press books against what is shown by then. An entry that is gone stays in the list, said to be gone, until the user takes
 * it out: nothing disappears from a booking by itself.
 *
 * @param booking read when it is needed: the form needs the rule of the selection first
 * @param known the entries of the product in stock, in the order they are shown
 */
export function useEntrySelection(booking: BookingForm<EntrySelectionValues>, known: () => readonly StockEntryResponse[] | undefined): EntrySelection {
  const { form } = booking;
  /** As known last, by id: what is gone is still called what it was. */
  const remembered = shallowReactive(new Map<string, StockEntryResponse>());
  const stale = shallowReactive(new Set<string>());
  watch(known, (entries) => entries?.forEach((entry) => remembered.set(String(entry.id), entry)), { immediate: true, flush: 'sync' });

  const inStock = computed(() => new Set(known()?.map(({ id }) => String(id)) ?? form.values.entryIds));
  const entriesOf = (ids: readonly string[]): StockEntryResponse[] => ids.flatMap((id) => remembered.get(id) ?? []);
  const chosen = computed(() => entriesOf(form.values.entryIds));
  /** What the others must agree with. */
  const first = computed(() => chosen.value.find(({ id }) => inStock.value.has(String(id))));

  const versions = computed(() => Object.fromEntries(chosen.value.map(({ id, version }) => [String(id), version])));
  watch(() => (sameValues(form.values.versions, versions.value, new Set()) ? undefined : versions.value), (now) => {
    if (now !== undefined) {
      booking.propose('versions', now);
    }
  }, { immediate: true });
  watch(form.busy, (isSending) => {
    if (isSending) {
      stale.clear(); // it was about an earlier press
    }
  });

  function reasonAgainst(entry: StockEntryResponse, isChosen: boolean): TextKey | undefined {
    if (!inStock.value.has(String(entry.id))) {
      return textKey('web.booking.entries.gone');
    }
    if (first.value !== undefined && stateOf(first.value) !== stateOf(entry)) {
      return textKey('web.booking.entries.otherState');
    }
    const isAlone = (known() ?? []).filter((other) => stateOf(other) === stateOf(entry)).length < AT_LEAST;
    return isAlone && !isChosen && known() !== undefined ? textKey('web.booking.entries.alone') : undefined;
  }
  const options = computed(() => {
    const listed = known() ?? [];
    const gone = chosen.value.filter(({ id }) => !listed.some((entry) => entry.id === id));
    return [...listed, ...gone].map((entry): SelectableEntry => {
      const value = String(entry.id);
      const isChosen = form.values.entryIds.includes(value);
      const reason = reasonAgainst(entry, isChosen);
      return { value, entry, disabled: reason !== undefined && !isChosen, hasChanged: stale.has(value), ...(reason === undefined ? {} : { reason }) };
    });
  });

  return {
    options, chosen,
    isPossible: computed(() => form.values.entryIds.length > 0 || options.value.some(({ disabled }) => !disabled)),
    check(ids) {
      const named = ids as string[];
      if (named.length < AT_LEAST) {
        return refusal('REQUIRED', textKey('web.booking.entries.atLeastTwo'));
      }
      if (named.some((id) => !inStock.value.has(id))) {
        return refusal('UNAVAILABLE', textKey('web.booking.entries.takeOutGone'));
      }
      return new Set(entriesOf(named).map(stateOf)).size > 1 ? refusal('NOT_USABLE', textKey('web.booking.entries.notTogether')) : undefined;
    },
    refused(error, sent = form.values.entryIds) {
      for (const { field } of error.fieldErrors) {
        const [, index] = STALE_ENTRY.exec(field) ?? [];
        const id = sent[Number(index)];
        if (id !== undefined) {
          stale.add(id);
        }
      }
    },
  };
}

/** What is said of a conflict that names entries: they are read again at once, so that the next press can book. */
export const conflictOfEntries = (error: ApiError): TextKey | undefined =>
  (error.fieldErrors.some(({ field }) => STALE_ENTRY.test(field)) ? textKey('web.booking.form.entriesChanged') : undefined);
