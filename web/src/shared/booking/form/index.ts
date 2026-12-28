/**
 * W19, W20: what the dialogs and pages of bookings are built from; loaded with them, never at the start. A form of a booking
 * calls `useProductBooking` (or `useBookingForm`, when it is not about one product) and draws its fields inside
 * `<BookingFields>`: `<ProductChoice>`, `<EntryChoice>`, `<AmountFields>`, `<BookingHeadFields>`; `useBookingPreview` asks the server what it
 * would book, `<ShortageNote>` says what is missing.
 * `<BookingDialog>` and `<BookingPage>` are the two frames around the same form component. Example: `features/bookings`.
 */
export { default as AmountFields } from './AmountFields.vue';
export { AMOUNT, AMOUNT_RULES, amountInput, amountRequest, exactly, lineAt, lineOf, type AmountInput, type QuickAmount } from './amounts';
export {
  requestedProduct, useBookedProduct, type BookedProduct, type ChosenProduct, type ScannedPackage,
} from './bookedProduct';
export { default as BookingDialog } from './BookingDialog.vue';
export { default as BookingFields } from './BookingFields.vue';
export { useBookingForm, type BookingForm, type BookingFormOptions } from './bookingForm';
export {
  EMPTY_HEAD, headRequest, NOTE_MAX_LENGTH, type BookingHead, type BookingHeadRequest, type BookingHeadValues, type BookingType,
} from './bookingHead';
export { default as BookingHeadFields } from './BookingHeadFields.vue';
export { default as BookingPage } from './BookingPage.vue';
export { useEntryOptions, useProductEntries, type EntryOption } from './entries';
export { default as EntryChoice } from './EntryChoice.vue';
export {
  useProductBooking, type ProductBooking, type ProductBookingOptions, type ProductBookingValues,
} from './productBooking';
export { PREVIEW_DELAY_MS, useBookingPreview, type BookingPreview, type BookingPreviewOptions } from './preview';
export { default as PreviewStatus } from './PreviewStatus.vue';
export { default as ProductChoice } from './ProductChoice.vue';
export { default as ShortageNote } from './ShortageNote.vue';
export { useStockTexts, type DueType } from './stockTexts';
