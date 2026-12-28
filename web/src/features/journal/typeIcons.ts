import { BOOKING_KINDS } from '@/shared/booking';
import type { IconName } from '@/shared/ui';
import type { BookingTypeName } from './journalApi';

/** W00.9: the pictograms of the bookings, as on every other page, a production like the action "cook". */
export const TYPE_ICONS: Readonly<Record<BookingTypeName, IconName>> = {
  PURCHASE: BOOKING_KINDS.purchase.icon,
  CONSUME: BOOKING_KINDS.consumption.icon,
  SPOIL: BOOKING_KINDS.spoilage.icon,
  OPEN: BOOKING_KINDS.opening.icon,
  TRANSFER: BOOKING_KINDS.transfer.icon,
  SPLIT: BOOKING_KINDS.split.icon,
  MERGE: BOOKING_KINDS.merge.icon,
  STATE_CHANGE: BOOKING_KINDS.stateChange.icon,
  INVENTORY: BOOKING_KINDS.amount.icon,
  PRODUCE: 'actionCook',
  REVERSAL: 'undo',
};
