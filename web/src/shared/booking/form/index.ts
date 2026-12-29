/**
 * W19, W20: what the dialogs and pages of bookings are built from; loaded with them, never at the start. A form of a booking
 * calls `useProductBooking` (or `useBookingForm`, when it is not about one product) and draws its fields inside
 * `<BookingFields>`: `<ProductChoice>`, `<EntryChoice>`, `<AmountFields>`, `<BookingHeadFields>`; `useBookingPreview` asks the server what it
 * would book, `<ShortageNote>` says what is missing. `useProposals` puts what the preview proposes into the fields without
 * input, `useRecordField` offers locations, stores and container types, `useFreezerConfirmations` with `<FreezerConfirmation>` asks
 * what must be confirmed before something not freezable goes into a freezer.
 * A booking about one entry the page hands over, against its newest state the page has read, is `useEntryBooking` with `<EntrySummary>`
 * (`useStockEntry` alone follows an entry). What the preview changes is worded with `useChangeTexts` and drawn with `<EffectList>`.
 * A booking about one entry chosen in the form names the version shown with `useSeenEntry`, which says what a refusal because of it means.
 * A booking about several entries, each with the version shown, is `useEntrySelection` with `<EntriesChoice>`; which due date a mixture gets
 * is `useDueDateChoice` with `<DueDateChoice>`.
 * Which fields there are, if that follows from what was read, is asked through `whileOpen`: it stays while a lost request can be repeated.
 * `<BookingDialog>` and `<BookingPage>` are the two frames around the same form component. Example: `features/bookings`.
 */
export { default as AmountFields } from './AmountFields.vue';
export { AMOUNT, AMOUNT_RULES, amountInput, amountRequest, exactly, fieldOfLine, lineAt, lineOf, PRICE, type AmountInput, type QuickAmount } from './amounts';
export {
  requestedProduct, useBookedProduct, type BookedProduct, type ChosenProduct, type ScannedPackage,
} from './bookedProduct';
export { packageOfEntry, useEnterableUnits, useUnitsOfEntry, type EnterableUnits,
  type UnitChoice } from './enterableUnits';
export { default as BookingDialog } from './BookingDialog.vue';
export { default as BookingFields } from './BookingFields.vue';
export { useBookingForm, type BookingForm, type BookingFormOptions, type BookingNotice } from './bookingForm';
export {
  EMPTY_HEAD, headRequest, NOTE_MAX_LENGTH, useBookingHead, type BookingHead, type BookingHeadRequest, type BookingHeadValues, type BookingType,
} from './bookingHead';
export { default as BookingHeadFields } from './BookingHeadFields.vue';
export { default as BookingPage } from './BookingPage.vue';
export { useChangeTexts, type EntryChange } from './changeTexts';
export { useDueDateChoice, type DueDateChoiceValues, type DueDateRule } from './dueDateChoice';
export { default as DueDateChoice } from './DueDateChoice.vue';
export { default as EffectList } from './EffectList.vue';
export { useEntryOptions, useProductEntries, type EntryOption, type UsableEntries } from './entries';
export { default as EntriesChoice } from './EntriesChoice.vue';
export {
  conflictOfEntries, fieldOfEntries, seenEntries, useEntrySelection, type EntrySelection, type EntrySelectionValues, type SelectableEntry,
} from './entrySelection';
export {
  useEntryBooking, useStockEntry, type EntryBooking, type EntryBookingOptions, type FollowedEntry,
} from './entryBooking';
export { default as EntryChoice } from './EntryChoice.vue';
export { default as EntryFacts } from './EntryFacts.vue';
export { default as EntrySummary } from './EntrySummary.vue';
export { FREEZER_RULE, useFreezerConfirmations, type FreezerConfirmations, type StockTarget } from './freezer';
export { default as FreezerConfirmation } from './FreezerConfirmation.vue';
export {
  useProductBooking, type ProductBooking, type ProductBookingOptions, type ProductBookingValues,
} from './productBooking';
export { PREVIEW_DELAY_MS, useBookingPreview, type BookingPreview, type BookingPreviewOptions, type PreviewAnswer } from './preview';
export { default as PreviewStatus } from './PreviewStatus.vue';
export { default as ProductChoice } from './ProductChoice.vue';
export { resolveCode, type ResolvedCode } from './productSearch';
export { isEmptied, isEntered, useProposals, withdrawInput, type FieldProposal, type ProposalOptions, type Proposals,
  type ProposalTarget } from './proposals';
export {
  loadContainerTypes, loadLocations, loadStores, useRecordField, type RecordField, type RecordFieldOptions,
} from './recordField';
export { dateOf, idOf, leftEmpty, numberOf, present, textOf } from './requestValues';
export { useSeenEntry, type SeenEntryCheck, type SeenEntryOptions } from './seenEntry';
export { default as ShortageNote } from './ShortageNote.vue';
export { useStockTexts, type DueType } from './stockTexts';
export { whileOpen } from './whileOpen';
export { keepInView } from './keepInView';
