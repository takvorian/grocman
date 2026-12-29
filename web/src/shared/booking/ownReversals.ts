import { onScopeDispose } from 'vue';
import type { StockEntryResponse, StockTransactionResponse } from '@/api';

/** W00.8, FM-BK-3: a booking the user has undone in this browser. */
export interface OwnReversal {
  /** What was undone, as it was booked. */
  readonly undone: StockTransactionResponse;
  /** Its entries as the reversal has left them; `undefined`: its answer was lost, so nobody knows whether it was undone. */
  readonly entries: readonly StockEntryResponse[] | undefined;
}

const listeners = new Set<(reversal: OwnReversal) => void>();

/**
 * D51: for a page that holds input on top of stock entries: what "undo" did to them is the user's own change, never that of someone else.
 * It hears of it before `stockChanged` makes the pages read again. Call it in setup.
 */
export function onOwnReversal(listener: (reversal: OwnReversal) => void): void {
  listeners.add(listener);
  onScopeDispose(() => listeners.delete(listener));
}

/** For the confirmation of a booking, which undoes it. */
export function reversedByUser(reversal: OwnReversal): void {
  listeners.forEach((listener) => listener(reversal));
}
