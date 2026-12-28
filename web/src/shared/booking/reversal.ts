import { api, call, type BlockingRecord, type BookingResponse, type ReversalRequest } from '@/api';
import type { IdempotencyHeaders } from './idempotency';

/** FM-BK-3: a later booking that has to be reversed first. */
export type BlockingBooking = BlockingRecord;

/** FM-BK-3, D54: the request that reverses a booking, for "undo" and for the journal; send it with a `createBookingSender`. */
export const reversalOf = (transactionId: number) =>
  (body: ReversalRequest, headers: IdempotencyHeaders): Promise<BookingResponse> =>
    call(api.reverseStockTransaction({ path: { id: transactionId }, body, headers }));

/** The page that shows one booking (W21): `{ name: JOURNAL_ROUTE, query: { transactionId } }`. */
export const JOURNAL_ROUTE = 'journal';
export const journalOf = (transactionId: number) => ({ name: JOURNAL_ROUTE, query: { transactionId } });
