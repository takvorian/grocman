import { computed, readonly, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { api, call, ErrorCode, isApiError, type ApiError, type BlockingRecord, type ReversalRequest, type StockTransactionResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import { createBookingSender } from '@/shared/booking/idempotency';
import { reversedByUser, type OwnReversal } from '@/shared/booking/ownReversals';
import { reversalOf } from '@/shared/booking/reversal';
import { isAnswerLost, isSessionAnswer } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form/storedMessages';
import { textKey, useText } from '@/shared/i18n';

const BAD_REQUEST = 400;
/** Of the sender: the user enters nothing. */
const INPUT = '';

export type UndoState =
  | { readonly is: 'offered' | 'running' | 'done' | 'lost' }
  | {
    readonly is: 'refused'; readonly reason: StoredText; readonly blockedBy: readonly BlockingRecord[];
    /** Trying again can help. */
    readonly again: boolean;
    /** The user has to give a reason (a key), which the page of the journal asks for: said only where it can be opened. */
    readonly inJournal: boolean;
  };
type Refusal = Extract<UndoState, { is: 'refused' }>;

const refused = (reason: StoredText, more: Partial<Refusal> = {}): Refusal =>
  ({ is: 'refused', reason, blockedBy: [], again: false, inJournal: false, ...more });

/** FM-BK-4: a reversal needs a key, and there is none it could take by itself. */
const needsReason = (): Refusal => refused({ key: textKey('web.booking.undo.needsReason') }, { inJournal: true });

export interface Undoing {
  readonly state: Readonly<ShallowRef<UndoState>>;
  /** The button is there: not yet undone, and trying (again) has a meaning. */
  readonly offered: ComputedRef<boolean>;
  /** How many of the bookings are undone. */
  readonly undone: Readonly<Ref<number>>;
  /** The reversal of the next one was sent without an answer: nobody knows whether that one is undone. */
  readonly isUnknown: Readonly<Ref<boolean>>;
  undo(): Promise<void>;
}

/** FM-BK-4: the key a reversal takes, as the booking types are set up now: the default one, if any. */
async function keyOfReversal(): Promise<{ keyId?: number; isMissing: boolean }> {
  const setup = (await call(api.listBookingTypes())).content.find(({ bookingType }) => bookingType === 'REVERSAL');
  const key = setup?.keys.find(({ isDefault }) => isDefault);
  return key === undefined ? { isMissing: setup?.required === true } : { keyId: key.id, isMissing: false };
}

/** What can be undone, as it was booked, or its number alone where that could not be read. */
export type UndoableBooking = StockTransactionResponse | { readonly id: number };

function tellPages(undone: UndoableBooking, entries: OwnReversal['entries']): void {
  if ('rows' in undone) {
    reversedByUser({ undone, entries });
  }
  stockChanged();
}

/**
 * W00.8, FM-BK-3: undoes a booking with its reversal, once: after a lost answer the same request with the same
 * `Idempotency-Key` goes again. It takes the default key of reversals; if one is required and there is no default, nothing is
 * sent and the user is led to the journal. Of several bookings made at once each has a request of its own, in the order given
 * (the last booked first, FM-BK-3); it stops at the first that is not undone, and "undo" then goes on with that one. Every answer that says that the stock is not what the pages show makes them read it again.
 */
export function useUndoing(bookings: readonly UndoableBooking[]): Undoing {
  const { locale } = useText();
  const state = shallowRef<UndoState>({ is: 'offered' });
  const undone = ref(0);
  const isUnknown = ref(false);
  const senders = bookings.map((booking) => createBookingSender({ post: reversalOf(booking.id),
    lost: () => tellPages(booking, undefined) }));

  /** A key that is refused, or wanted after all: the setup has changed since it was read, so trying again reads the new one. */
  const refusal = (error: ApiError, language: string): UndoState => (error.errorsOf('keyId').length > 0
    ? refused({ key: textKey('web.booking.undo.reasonChanged') }, { again: true })
    : refused({ text: error.fieldErrors[0]?.message ?? error.detail, language },
      { blockedBy: error.blockedBy, again: error.code === ErrorCode.CONCURRENT_MODIFICATION }));

  /**
   * The request, or why there is none. A repetition is what it was: the setup is not read again, because what is said when that
   * fails ("not undone") may be wrong for a request whose answer was lost.
   */
  async function prepared(isRepeat: boolean): Promise<ReversalRequest | Refusal> {
    if (isRepeat) {
      return {};
    }
    try {
      const { keyId, isMissing } = await keyOfReversal();
      return isMissing ? needsReason() : keyId === undefined ? {} : { keyId };
    } catch (error) {
      if (!isApiError(error) || isSessionAnswer(error)) {
        throw error;
      }
      return refused({ key: textKey('web.booking.undo.setupFailed') }, { again: true });
    }
  }

  async function undo(): Promise<void> {
    if (state.value.is === 'running') {
      return;
    }
    state.value = { is: 'running' };
    const language = locale.value;
    try {
      for (const [index, sender] of [...senders.entries()].slice(undone.value)) {
        const request = await prepared(sender.isRepeat(INPUT));
        if ('is' in request) {
          state.value = request;
          return;
        }
        const { entries } = await sender.send(INPUT, () => request);
        undone.value += 1;
        tellPages(bookings[index] as UndoableBooking, entries);
      }
      state.value = { is: 'done' };
    } catch (error) {
      if (!isApiError(error) || isSessionAnswer(error)) {
        state.value = { is: 'offered' };
        throw error;
      }
      state.value = isAnswerLost(error) ? { is: 'lost' } : refusal(error, language);
      if (!isAnswerLost(error) && error.status !== BAD_REQUEST) {
        stockChanged();
      }
    } finally {
      isUnknown.value = senders[undone.value]?.hasUnanswered() === true;
    }
  }

  return {
    state: readonly(state), undone: readonly(undone), isUnknown: readonly(isUnknown), undo,
    offered: computed(() => state.value.is !== 'done' && !(state.value.is === 'refused' && !state.value.again)),
  };
}
