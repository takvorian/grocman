import { readonly, shallowRef, type ShallowRef } from 'vue';
import type { BookingKind, BookingResult } from './requests';
import { stockChanged } from './stockRevision';

/** What is confirmed: the booking of a dialog, stock entries saved together in their table (W06.6), or the first stock of a new product (W05.4). */
export type BookedKind = BookingKind | 'entries' | 'initialStock';

/** W00.8: what the confirmation of a booking says; without a transaction there is nothing to undo. */
export interface BookedNotice {
  readonly id: number;
  readonly kind: BookedKind;
  readonly result: BookingResult;
  /** What was booked, for a result without the content of its transaction: the name of the product. */
  readonly subject: string | undefined;
}

const notices = shallowRef<readonly BookedNotice[]>([]);
/** Those that must stay although a new booking arrives: in use, being undone, or with something the user must read. */
const kept = new Set<number>();
let nextId = 1;

/**
 * W00.8, Q-UX-5: something was booked. Tells every page that the stock has changed and shows the confirmation with "undo" in
 * the notice area. The host calls it for every dialog that reports `booked`; a page that books calls it itself. The
 * confirmation belongs to no page: it stays when the user goes on. A new one takes the place of the last, unless that is
 * being used or undone, or says that undoing failed.
 */
export function bookingDone(kind: BookedKind, result: BookingResult, subject?: string): void {
  stockChanged();
  confirmBooking(kind, result, subject);
}

/** Only the confirmation, for whoever has said already that the stock has changed (`stockChanged`): what it names is read first. */
export function confirmBooking(kind: BookedKind, result: BookingResult, subject?: string): void {
  notices.value = [...notices.value.filter(({ id }) => kept.has(id)), { id: nextId, kind, result, subject }];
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
