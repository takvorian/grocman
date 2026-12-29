import type { StockBookingResponse } from '@/api';
import type { BookingResult } from '@/shared/booking';

/**
 * W00.8: a booking as its confirmation names it, where the amounts of its rows are none the user has entered: by what there is afterwards, which the
 * confirmation says of a row without an amount.
 *
 * @param named which of the rows
 */
export function asOutcome({ transaction }: BookingResult, named = (rows: StockBookingResponse[]) => rows): BookingResult {
  return transaction === undefined ? {} : { transaction: { ...transaction,
    rows: named(transaction.rows).map((row) => (row.enteredAmount === undefined ? { ...row, amount: 0 } : row)) } };
}
