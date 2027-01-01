/**
 * W00.7: the form building block. An edit page calls `useForm({ id, initial, rules, save, … })`, binds its fields with
 * `v-bind="form.bind('name')"` and shows `<FormStatus :form="form" />`; see CLAUDE.md, "How to build an edit page".
 */
export { conflictAtField } from './conflicts';
export { useDialogRequest, type DialogRequest, type DialogRequestOptions } from './dialogRequest';
export { default as FormActions } from './FormActions.vue';
export { default as FormStatus } from './FormStatus.vue';
export { default as RecordUnavailable } from './RecordUnavailable.vue';
export { navigateAfterSave, type LeaveRequests } from './navigation';
export { patchBody } from './patch';
export { useRecordRefresh, type RecordRefreshOptions } from './recordRefresh';
export {
  NO_RECORD_ID, parseRecordId, useRoutedRecord, type RecordState, type RoutedRecord, type RoutedRecordOptions,
} from './routedRecord';
export type { StoredArgument } from './storedArguments';
export {
  pageMessageOf, serverFieldMessage, TRY_AGAIN, useStoredMessages, type StoredFieldMessage, type StoredMessages, type StoredText,
} from './storedMessages';
export {
  confirmDiscard, confirmLeave, guardUnsavedChanges, hasUnsavedChanges, leaveRequestCount, leaveWaitsForSave, stayCount, trackUnsavedChanges,
} from './unsavedChanges';
export {
  useForm, type FieldBinding, type Form, type FormMessage, type FormOptions, type FormState, type SaveContext,
} from './useForm';
export {
  calendarDate, decimal, localDateTime, maxLength, pattern, positive, required, wholeNumber, type DecimalRule, type FormRules, type ValidationContext,
  type ValidationMessage, type Validator,
} from './validators';
