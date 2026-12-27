/**
 * W03.3, W19, W20: the one way a page opens the dialog of a booking. The page asks with `openBooking`; the package that
 * builds a dialog registers it (`features/<feature>/bookingDialogs.ts`); neither knows the other.
 */
export {
  defineBookingDialogs, isBookingAvailable, openBooking, openedBooking, registerBookingDialogs, type BookingDialogEvents,
  type BookingDialogLoader, type BookingDialogProps, type BookingDialogs, type BookingOptions, type OpenBooking,
} from './dialogs';
export { BOOKING_KINDS, type BookingKindInfo } from './kinds';
export type {
  BookedEntry, BookingKind, BookingProduct, BookingRequest, BookingRequests, BookingResult, BookingStart,
} from './requests';
