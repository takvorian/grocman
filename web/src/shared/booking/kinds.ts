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
  purchase: book(textKey('web.stock.booking.purchase'), 'bookingPurchase'),
  consumption: book(textKey('web.stock.booking.consumption'), 'bookingConsumption'),
  spoilage: book(textKey('web.stock.booking.spoilage'), 'bookingSpoilage'),
  opening: book(textKey('web.stock.booking.opening'), 'bookingOpening'),
  transfer: book(textKey('web.stock.booking.transfer'), 'bookingTransfer'),
  split: book(textKey('web.stock.booking.split'), 'bookingSplit'),
  merge: book(textKey('web.stock.booking.merge'), 'bookingMerge'),
  stateChange: book(textKey('web.stock.booking.stateChange'), 'bookingStateChange'),
  amount: book(textKey('web.stock.booking.amount'), 'bookingAmount'),
  dueDate: book(textKey('web.stock.booking.dueDate'), 'bookingDueDate'),
  chillFrom: book(textKey('web.stock.booking.chillFrom'), 'bookingChillFrom'),
  container: book(textKey('web.stock.booking.container'), 'bookingContainer'),
  note: book(textKey('web.stock.booking.note'), 'bookingNote'),
  shoppingList: { label: textKey('web.stock.booking.shoppingList'), icon: 'shopping', permission: 'SHOPPING_WRITE' },
};
