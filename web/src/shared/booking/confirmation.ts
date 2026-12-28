import { readonly, shallowRef, type ShallowRef } from 'vue';
import type { BookingKind, BookingResult } from './requests';
import { stockChanged } from './stockRevision';

/** W00.8: what the confirmation of a booking says; without a transaction there is nothing to undo. */
export interface BookedNotice {
  readonly id: number;
  readonly kind: BookingKind;
  readonly result: BookingResult;
  /** What was booked, for a result without a transaction: the name of the product. */
  readonly subject: string | undefined;
}

const notices = shallowRef<readonly BookedNotice[]>([]);
/** Those that must stay although a new booking arrives: in use, being undone, or with something the user must read. */
const kept = new Set<number>();
let nextId = 1;

/**
 * What the confirmation names. The rows of a merge are what was poured from one entry into another, and that of an entry which has changed its
 * state as a whole is the difference between what went in and what came out: neither is what the user has booked. Named is what there is
 * afterwards, which the confirmation says of a row without an amount.
 */
function named(kind: BookingKind, result: BookingResult): BookingResult {
  const { transaction } = result;
  if (transaction === undefined || (kind !== 'merge' && kind !== 'stateChange')) {
    return result;
  }
  const rows = kind === 'merge' ? transaction.rows.slice(0, 1) : transaction.rows;
  return { transaction: { ...transaction, rows: rows.map((row) => (row.enteredAmount === undefined ? { ...row, amount: 0 } : row)) } };
}

/**
 * W00.8, Q-UX-5: something was booked. Tells every page that the stock has changed and shows the confirmation with "undo" in
 * the notice area. The host calls it for every dialog that reports `booked`; a page that books calls it itself. The
 * confirmation belongs to no page: it stays when the user goes on. A new one takes the place of the last, unless that is
 * being used or undone, or says that undoing failed.
 */
export function bookingDone(kind: BookingKind, result: BookingResult, subject?: string): void {
  stockChanged();
  notices.value = [...notices.value.filter(({ id }) => kept.has(id)), { id: nextId, kind, result: named(kind, result), subject }];
  nextId += 1;
}

/** For the confirmation: whether it stays when the next booking arrives. */
export function keepBookedNotice(id: number, keeps: boolean): void {
  if (keeps) {
    kept.add(id);
  } else {
    kept.delete(id);
  }
}

export function dismissBookedNotice(id: number): void {
  kept.delete(id);
  notices.value = notices.value.filter((notice) => notice.id !== id);
}

/** The session ended: the next user neither reads nor undoes what was booked. */
export function clearBookedNotices(): void {
  kept.clear();
  notices.value = [];
}

/** For the notice area. */
export function bookedNotices(): Readonly<ShallowRef<readonly BookedNotice[]>> {
  return readonly(notices) as Readonly<ShallowRef<readonly BookedNotice[]>>;
}
