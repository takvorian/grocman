import { computed, nextTick, shallowRef, watch, type ComputedRef } from 'vue';
import type { ApiError, StockEntryResponse } from '@/api';
import { isRefusal } from '@/shared/composables/lostAnswer';
import { valueAt } from '@/shared/form/paths';
import type { BookingForm } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';

export interface SeenEntryOptions {
  /** The entry chosen, as the form shows it now; `undefined` while it cannot show it (its list could not be read). */
  entry: () => StockEntryResponse | undefined;
  /** The paths of its id and its version in the form and in the request: `lines[0].stockEntryId`, `lines[0].version`. */
  entryField: string;
  versionField: string;
  /** Reads again what the form shows of the entry, never touching the input; `entry` then answers the state read. */
  refresh: () => Promise<unknown>;
  /** The stock is not what the pages show (`events.changed` of the form). */
  changed: () => void;
}

export interface SeenEntryCheck {
  /** Reads a preview, which refuses what the booking would refuse: an entry that is not as it was shown is then read again at once. */
  watched<T>(read: () => Promise<T>): Promise<T>;
  /**
   * A preview has found the entry changed, and the form shows it as it is now, which it says once: until the next press or another choice. A press
   * books what is shown, so nothing stops for it. Not while the user's own booking has no answer: that may be what changed it.
   */
  readonly hasMoved: ComputedRef<boolean>;
}

/** Used up, or deleted with the reversal of what had made it. */
const GONE: readonly string[] = ['STOCK_ENTRY_CLOSED', 'UNKNOWN_ID'];
const BAD_REQUEST = 400;

/**
 * D59, D66, D72: for a booking about one entry chosen in the form (transfer, split, a change of state): the entry goes with the version the
 * form shows. It is a value of the form, and it follows what is shown, as long as the form may change. It is no input: a repetition after a lost
 * answer is the request that was sent, with the version it was sent with (`useBookingForm`).
 *
 * If somebody else has changed the entry since, the server refuses the booking (409 on the version): nothing is booked,
 * the form shows the entry as it is now, proposals are asked for again, input stays, all that is said, and the next press books. An entry
 * that is used up or gone is said to be. While the form cannot show the entry nothing is sent at all.
 *
 * The preview is asked with the version shown, too (not with that of the form, which waits while a request without answer can be repeated).
 * Call this before the preview is made.
 */
export function useSeenEntry<V extends BookingHeadValues>(booking: BookingForm<V>,
  { entry, entryField, versionField, refresh, changed }: SeenEntryOptions): SeenEntryCheck {
  const { form } = booking;
  const held = (path: string) => valueAt(form.values, path) as string;
  const shownVersion = (): string => String(entry()?.version ?? '');

  watch(() => (held(versionField) === shownVersion() ? undefined : shownVersion()), (version) => {
    if (version !== undefined) {
      booking.propose(versionField, version);
    }
  }, { immediate: true, flush: 'sync' });

  const isGone = (error: ApiError): boolean => error.errorsOf(entryField).some(({ code }) => GONE.includes(code));
  const isAboutEntry = (error: ApiError): boolean => isGone(error) || error.errorsOf(versionField).length > 0;

  booking.beforeSending(async () => {
    if (held(entryField) === '' || held(versionField) !== '') {
      return undefined;
    }
    await refresh();
    return { reason: shownVersion() === '' ? 'entryUnread' : 'shownNow', fields: [] };
  });
  booking.explainRefusal(async (error, values) => {
    if (!isAboutEntry(error)) {
      return undefined;
    }
    const sent = valueAt(values, versionField) as string; // a repetition names an older one than the form holds
    if (error.status === BAD_REQUEST) {
      changed(); // of a conflict and an entry used up the form has told already
    }
    await nextTick(); // what follows the stock reads first; the reading below then is the one that counts
    await refresh();
    if (isGone(error)) {
      return { reason: 'entryGone', fields: [] };
    }
    return { reason: ['', sent].includes(shownVersion()) ? 'entryNotShown' : 'entryChanged', fields: [] };
  });

  /** The entry a preview has found changed. */
  const moved = shallowRef<string>();
  watch(form.busy, () => {
    moved.value = undefined;
  });
  async function showPresent(): Promise<void> {
    const [id, before] = [held(entryField), shownVersion()];
    await refresh();
    if (id === held(entryField) && !['', before].includes(shownVersion())) {
      moved.value = id;
    }
  }

  return {
    hasMoved: computed(() => moved.value !== undefined && moved.value === held(entryField) && !booking.hasUnanswered.value),
    async watched(read) {
      try {
        return await read();
      } catch (error) {
        if (isRefusal(error) && isAboutEntry(error) && !form.busy.value) { // at a press `explainRefusal` does it
          void showPresent();
        }
        throw error;
      }
    },
  };
}
