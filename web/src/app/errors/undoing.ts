import { computed, readonly, shallowRef, type ComputedRef, type ShallowRef } from 'vue';
import { api, call, ErrorCode, isApiError, type ApiError, type BlockingRecord } from '@/api';
import { stockChanged } from '@/shared/booking';
import { createBookingSender } from '@/shared/booking/idempotency';
import { isAnswerLost, isSessionAnswer } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form/storedMessages';
import { useText } from '@/shared/i18n';

const BAD_REQUEST = 400;

export type UndoState =
  | { readonly is: 'offered' | 'running' | 'done' | 'lost' }
  | { readonly is: 'refused'; readonly reason: StoredText; readonly blockedBy: readonly BlockingRecord[]; readonly again: boolean };

export interface Undoing {
  readonly state: Readonly<ShallowRef<UndoState>>;
  /** The button is there: not yet undone, and trying (again) has a meaning. */
  readonly offered: ComputedRef<boolean>;
  undo(): Promise<void>;
}

/**
 * W00.8, FM-BK-3: undoes a booking with its reversal, once: after a lost answer the same request with the same
 * `Idempotency-Key` goes again. Every answer that says that the stock is not what the pages show makes them read it again.
 */
export function useUndoing(transactionId: number): Undoing {
  const { locale } = useText();
  const state = shallowRef<UndoState>({ is: 'offered' });
  const sender = createBookingSender({
    post: (body: Record<string, never>, headers) =>
      call(api.reverseStockTransaction({ path: { id: transactionId }, body, headers })),
    lost: stockChanged,
  });

  const refusal = (error: ApiError, language: string): UndoState => ({
    is: 'refused', blockedBy: error.blockedBy, again: error.code === ErrorCode.CONCURRENT_MODIFICATION,
    reason: { text: error.fieldErrors[0]?.message ?? error.detail, language },
  });

  async function undo(): Promise<void> {
    if (state.value.is === 'running') {
      return;
    }
    state.value = { is: 'running' };
    const language = locale.value;
    try {
      await sender.send('', () => ({}));
      state.value = { is: 'done' };
      stockChanged();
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
    state: readonly(state), undo,
    offered: computed(() => state.value.is !== 'done' && !(state.value.is === 'refused' && !state.value.again)),
  };
}
