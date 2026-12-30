import { computed, nextTick, onMounted, shallowRef, watch, type ComputedRef } from 'vue';
import { api, call, ErrorCode, isApiError, type StockEntryResponse } from '@/api';
import { isFocusLost } from '@/shared/composables/focusReturn';
import { useReading, type Reading } from '@/shared/composables/useReading';
import { useStockRevision } from '../stockRevision';
import { useBookingForm, type BookingForm, type BookingFormOptions } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';
import type { FieldProposal } from './proposals';

/** An entry a page has handed over, as it is now. */
export interface FollowedEntry {
  /** As read last; until then, and while it cannot be read, what is known of it. */
  readonly current: ComputedRef<StockEntryResponse>;
  /** `closed`: it has been used up; `gone`: there is none (any more). */
  readonly state: ComputedRef<'open' | 'closed' | 'gone'>;
  /** For `<ReferenceFailure>`. */
  readonly reading: Pick<Reading<unknown>, 'failed' | 'loading' | 'load'>;
}

/**
 * W03.7: reads the entry by its id when the form opens and whenever the stock has changed: the page that handed it over may show
 * an older state. Draw it with `<EntrySummary>`.
 */
export function useStockEntry(handedOver: StockEntryResponse): FollowedEntry {
  const current = shallowRef(handedOver);
  const isGone = shallowRef(false);
  const reading = useReading(async (signal) => {
    try {
      return await call(api.getStockEntry({ path: { id: handedOver.id }, signal }));
    } catch (error) {
      if (isApiError(error, ErrorCode.NOT_FOUND)) {
        return null;
      }
      throw error;
    }
  });
  watch(reading.value, (read) => {
    if (read !== undefined) { // else it could not be read: what was known stays
      current.value = read ?? current.value;
      isGone.value = read === null;
    }
  }, { flush: 'sync' });
  watch(useStockRevision(), () => void reading.load(), { immediate: true });
  return {
    current: computed(() => current.value), reading,
    state: computed(() => (isGone.value ? 'gone' : current.value.closedAt === undefined ? 'open' : 'closed')),
  };
}

export interface EntryBookingOptions<V extends BookingHeadValues, Body> extends Omit<BookingFormOptions<V, Body>, 'refresh' | 'isAgainstVersion'> {
  /** The entry the page handed over. */
  entry: StockEntryResponse;
  /**
   * What the fields hold of this state of the entry, by their path, its version among them (`lines[0].version`, as text): no input of
   * the user. The version belongs to what is entered, so that another one is another booking.
   */
  taken: (entry: StockEntryResponse) => readonly FieldProposal[];
  /** Q-UX-1: the field that has the focus when the form opens. */
  firstField: string;
  /** Whether there is anything to book about this state of the entry, as far as is known; without it, always. */
  isApplicable?: (entry: StockEntryResponse) => boolean;
}

export interface EntryBooking<V extends BookingHeadValues> {
  readonly booking: BookingForm<V>;
  readonly entry: FollowedEntry;
  /** The entry is there with something to book about it, or something was sent that can still be repeated. Else the form shows no fields. */
  readonly isBookable: ComputedRef<boolean>;
}

/**
 * W03.7, FM-BK-16, D59: a booking form about one entry the page hands over, against the newest state of it the page has read: that is what
 * `<EntrySummary>` shows, so what is shown and the version sent always agree. A newer state is taken at once, also beside input, which stays,
 * and while a booking has no answer; the input was made for another state then, so the next press books nothing, once, and says so, unless the
 * user has asked for the newer state ("reload"). The server refuses (409) what was entered against a state the page has not read again yet.
 * After a lost answer the same input is the same booking (FM-BK-6) only while the newest state is the one it was sent against, however often
 * it was changed and changed back; against another state it is a booking of its own.
 */
export function useEntryBooking<V extends BookingHeadValues, Body>({ entry: handedOver, taken, firstField, isApplicable = () => true, ...options }:
  EntryBookingOptions<V, Body>): EntryBooking<V> {
  const entry = useStockEntry(handedOver);
  /** The state the form holds; taken once, or a proposal would clear what the server has said at a field. */
  let held: StockEntryResponse | undefined;
  /** D59: a newer state has come beside input, and no press has stopped for it yet. */
  let isInputOlder = false;
  function take(): void {
    if (held !== undefined && held.version !== entry.current.value.version && booking.form.dirty.value) {
      isInputOlder = true;
    }
    held = entry.current.value;
    taken(entry.current.value).forEach(({ path, value }) => booking.form.propose(path, value));
  }
  const booking: BookingForm<V> = useBookingForm<V, Body>({
    ...options, isAgainstVersion: true,
    refresh: async () => {
      await entry.reading.load();
      take();
      isInputOlder = false; // the user has asked for it
      return undefined;
    },
  });
  const { form } = booking;
  watch(form.dirty, (hasInput) => {
    isInputOlder &&= hasInput;
  }, { flush: 'sync' });
  booking.beforeSending(() => {
    const isStopped = isInputOlder;
    isInputOlder = false;
    return Promise.resolve(isStopped ? { reason: 'entryChanged', fields: [] } : undefined);
  });
  // not between a press and its answer. After the page has drawn what was typed: a value put in its place before that would never reach the
  // field, which would go on showing the typed one
  watch(() => (form.busy.value ? undefined : entry.current.value), (now) => {
    if (now !== undefined && now !== held) {
      take();
    }
  }, { immediate: true, flush: 'post' });

  const isBookable = computed(() => (entry.state.value === 'open' && isApplicable(entry.current.value)) || form.busy.value
    || booking.hasUnanswered.value);

  async function focus(find: () => HTMLElement | null): Promise<void> {
    await nextTick();
    (find() ?? document.getElementById(booking.frameId))?.focus();
  }
  onMounted(() => focus(() => document.getElementById(form.idOf(firstField))));
  /** Q-UX-1: the fields go with the entry; the form keeps the focus. What was entered can never be booked: leaving asks nothing. */
  watch(isBookable, async (now) => {
    if (!now) {
      booking.clear();
      take();
    }
    if (document.getElementById(booking.frameId)?.contains(document.activeElement) === true) {
      await nextTick();
      if (isFocusLost()) {
        await focus(() => null);
      }
    }
  });
  return { booking, entry, isBookable };
}
