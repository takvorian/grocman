import type { StockBookingResponse } from '@/api';
import type { BookingResult } from '@/shared/booking';

/**
 * W00.8: a booking as its confirmation names it, where the amounts of its rows are none of what the user has made: by what there is afterwards,
 * which the confirmation says of a row without a change and without an amount entered.
 *
 * @param made which of the rows are about it
 */
export function asOutcome({ transaction }: BookingResult, made: (rows: StockBookingResponse[]) => StockBookingResponse[]): BookingResult {
  return transaction === undefined ? {} : { transaction: { ...transaction, rows: made(transaction.rows).map(asResult) } };
}

function asResult(row: StockBookingResponse): StockBookingResponse {
  const result = { ...row, amount: 0 };
  delete result.enteredAmount;
  delete result.enteredUnit;
  return result;
}

/** FM-BK-15: the entry that a part became, else the entry itself, which was changed as a whole. */
export function changedEntries(rows: StockBookingResponse[]): StockBookingResponse[] {
  const parts = rows.filter(({ entryCreated }) => entryCreated);
  return parts.length > 0 ? parts : rows;
}
