import type { StockBookingResponse, StockTransactionResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import type { BookedKind, BookedNotice } from '@/shared/booking/confirmation';

/** The most rows of a booking the confirmation names. */
const NAMED_ROWS = 3;

/** W00.8: what the confirmation of each booking says; `{0}`: what was booked. */
const DONE: Readonly<Record<BookedKind, TextKey>> = {
  purchase: textKey('web.booking.done.purchase'),
  consumption: textKey('web.booking.done.consumption'),
  spoilage: textKey('web.booking.done.spoilage'),
  opening: textKey('web.booking.done.opening'),
  transfer: textKey('web.booking.done.transfer'),
  split: textKey('web.booking.done.split'),
  merge: textKey('web.booking.done.merge'),
  stateChange: textKey('web.booking.done.stateChange'),
  amount: textKey('web.booking.done.amount'),
  dueDate: textKey('web.booking.done.dueDate'),
  chillFrom: textKey('web.booking.done.chillFrom'),
  container: textKey('web.booking.done.container'),
  note: textKey('web.booking.done.note'),
  shoppingList: textKey('web.booking.done.shoppingList'),
  entries: textKey('web.booking.done.entries'),
  initialStock: textKey('web.booking.done.initialStock'),
};

/** The entries the booking was made for; what became an entry of its own is the same stock a second time (FM-BK-10 to 13). */
function namedRows(rows: readonly StockBookingResponse[]): readonly StockBookingResponse[] {
  const existing = rows.filter(({ entryCreated }) => !entryCreated);
  return existing.length > 0 ? existing : rows;
}

/** W00.8: names what was booked in the amounts of the server; nothing is added up. */
export function useBookedTexts(): (notice: BookedNotice) => string {
  const { t } = useText();
  const format = useFormat();

  /** As entered, else what changed; a booking of a whole entry changes no amount (0): then what it holds. */
  function amountOf({ enteredAmount, enteredUnit, amount, amountNew, unit }: StockBookingResponse): string {
    return enteredAmount !== undefined && enteredUnit !== undefined ? format.amount(enteredAmount, enteredUnit.abbreviation)
      : format.amount(amount === 0 ? amountNew : Math.abs(amount), unit.abbreviation);
  }

  /** After a state change also the state, which is what the booking was made for. */
  function named(row: StockBookingResponse, type: StockTransactionResponse['type']): string {
    return type === 'STATE_CHANGE' && row.stateTo !== undefined
      ? t('web.booking.done.rowInState', [amountOf(row), row.product.name, row.stateTo.name])
      : t('web.booking.done.row', [amountOf(row), row.product.name]);
  }

  function booked(done: TextKey, transaction: StockTransactionResponse): string {
    const rows = namedRows(transaction.rows);
    const first = rows.slice(0, NAMED_ROWS).map((row) => named(row, transaction.type)).join(', ');
    return t(done, [rows.length > NAMED_ROWS
      ? t('web.booking.done.more', [first, format.number(rows.length - NAMED_ROWS)]) : first]);
  }

  return ({ kind, result: { transaction, later = [] }, subject }) => {
    if (transaction === undefined) {
      return t(DONE[kind], [subject ?? '']);
    }
    // W06.6: a save of the table is a transfer, a correction or both, each named as what it is
    return kind !== 'entries' ? booked(DONE[kind], transaction)
      : [transaction, ...later].map((one) => booked(one.type === 'TRANSFER' ? DONE.transfer : DONE.entries, one)).join(' · ');
  };
}
