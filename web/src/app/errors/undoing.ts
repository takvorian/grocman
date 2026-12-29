import { computed, readonly, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { api, call, ErrorCode, isApiError, type ApiError, type BlockingRecord, type ReversalRequest } from '@/api';
import { stockChanged } from '@/shared/booking';
import { createBookingSender } from '@/shared/booking/idempotency';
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
  undo(): Promise<void>;
}

/** FM-BK-4: the key a reversal takes, as the booking types are set up now: the default one, if any. */
async function keyOfReversal(): Promise<{ keyId?: number; isMissing: boolean }> {
  const setup = (await call(api.listBookingTypes())).content.find(({ bookingType }) => bookingType === 'REVERSAL');
  const key = setup?.keys.find(({ isDefault }) => isDefault);
  return key === undefined ? { isMissing: setup?.required === true } : { keyId: key.id, isMissing: false };
}

/**
 * W00.8, FM-BK-3: undoes a booking with its reversal, once: after a lost answer the same request with the same
 * `Idempotency-Key` goes again. It takes the default key of reversals; if one is required and there is no default, nothing is
 * sent and the user is led to the journal. Of several bookings made at once each has a request of its own, in the order given
 * (the last booked first, FM-BK-3); it stops at the first that is not undone, and "undo" then goes on with that one. Every answer that says that the stock is not what the pages show makes them read it again.
 */
export function useUndoing(transactionIds: readonly number[]): Undoing {
  const { locale } = useText();
  const state = shallowRef<UndoState>({ is: 'offered' });
  const undone = ref(0);
  const senders = transactionIds.map((id) => createBookingSender({ post: reversalOf(id), lost: stockChanged }));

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
      for (const sender of senders.slice(undone.value)) {
        const request = await prepared(sender.isRepeat(INPUT));
        if ('is' in request) {
          state.value = request;
          return;
        }
        await sender.send(INPUT, () => request);
        undone.value += 1;
        stockChanged();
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
    }
  }

  return {
    state: readonly(state), undone: readonly(undone), undo,
    offered: computed(() => state.value.is !== 'done' && !(state.value.is === 'refused' && !state.value.again)),
  };
}
