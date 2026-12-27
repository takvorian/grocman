import type { Permission } from '@/api';
import { textKey, type TextKey } from '@/shared/i18n';
import type { IconName } from '@/shared/ui';
import type { BookingKind } from './requests';

/** W00.9, Q-UX-4: what a booking is called and its pictogram, the same everywhere, and what it needs. */
export interface BookingKindInfo {
  label: TextKey;
  icon: IconName;
  permission: Permission;
}

const book = (label: TextKey, icon: IconName): BookingKindInfo => ({ label, icon, permission: 'STOCK_BOOK' });

export const BOOKING_KINDS: Readonly<Record<BookingKind, BookingKindInfo>> = {
  purchase: book(textKey('web.booking.purchase'), 'bookingPurchase'),
  consumption: book(textKey('web.booking.consumption'), 'bookingConsumption'),
  spoilage: book(textKey('web.booking.spoilage'), 'bookingSpoilage'),
  opening: book(textKey('web.booking.opening'), 'bookingOpening'),
  transfer: book(textKey('web.booking.transfer'), 'bookingTransfer'),
  split: book(textKey('web.booking.split'), 'bookingSplit'),
  merge: book(textKey('web.booking.merge'), 'bookingMerge'),
  stateChange: book(textKey('web.booking.stateChange'), 'bookingStateChange'),
  amount: book(textKey('web.booking.amount'), 'bookingAmount'),
  dueDate: book(textKey('web.booking.dueDate'), 'bookingDueDate'),
  chillFrom: book(textKey('web.booking.chillFrom'), 'bookingChillFrom'),
  container: book(textKey('web.booking.container'), 'bookingContainer'),
  note: book(textKey('web.booking.note'), 'bookingNote'),
  shoppingList: { label: textKey('web.booking.shoppingList'), icon: 'shopping', permission: 'SHOPPING_WRITE' },
};
