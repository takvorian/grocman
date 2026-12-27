import { onTestFinished } from 'vitest';
import { registerBookingDialogs, type BookingKind, type BookingRequest } from '@/shared/booking';

/** Test support only: what the test dialog does to the test server when the user books. */
export const bookingTest: { book: (request: BookingRequest) => unknown } = { book: () => undefined };

export const EVERY_KIND: readonly BookingKind[] = ['purchase', 'consumption', 'spoilage', 'opening', 'transfer', 'split', 'merge',
  'stateChange', 'amount', 'dueDate', 'chillFrom', 'container', 'note', 'shoppingList'];

/** Registers the test dialog for the kinds, for this test only. */
export function withBookings(kinds: readonly BookingKind[] = EVERY_KIND, book: (request: BookingRequest) => unknown = () => undefined): void {
  bookingTest.book = book;
  onTestFinished(registerBookingDialogs(Object.fromEntries(kinds.map((kind) => [kind, () => import('./TestBookingDialog.vue')]))));
}
