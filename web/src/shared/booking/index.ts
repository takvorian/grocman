/**
 * W03.3, W19, W20: the one way a page opens the dialog of a booking and learns that the stock has changed. The page asks
 * through `useStockBooking`; the package that builds a dialog registers it (`features/<feature>/bookingDialogs.ts`); neither
 * knows the other. What the dialogs themselves are built from is in `@/shared/booking/form`.
 */
export { bookingDone } from './confirmation';
export {
  defineBookingDialogs, isBookingAvailable, openBooking, openedBooking, overrideBookingDialogs, registerBookingDialogs,
  type BookingDialogEvents, type BookingDialogLoader, type BookingDialogProps, type BookingDialogs, type OpenBooking,
} from './dialogs';
export { onOwnReversal, type OwnReversal } from './ownReversals';
export { stockChanged, useStockBooking, useStockRevision, type StockBooking } from './stockRevision';
export { BOOKING_KINDS, type BookingKindInfo } from './kinds';
export type {
  BookedEntry, BookingKind, BookingProduct, BookingRequest, BookingRequests, BookingResult, BookingStart,
} from './requests';
