/**
 * The building blocks of a master-data page: a list with the chosen record beside it (W07–W10). Each solves one thing
 * and knows nothing of the page; the page puts them together (CLAUDE.md, "How to build a master-data page"; examples
 * `features/units`, `features/locations`).
 */
export { default as ListAndPanel } from './ListAndPanel.vue';
export { default as OrderToggle } from './OrderToggle.vue';
export { default as PageNote } from './PageNote.vue';
export { default as RecordCreateDialog } from './RecordCreateDialog.vue';
export { default as RecordDialog } from './RecordDialog.vue';
export { default as RecordLink } from './RecordLink.vue';
export { default as RecordMessage } from './RecordMessage.vue';
export { default as RecordOrderList } from './RecordOrderList.vue';
export { default as RecordPanel } from './RecordPanel.vue';
export { default as RecordSection } from './RecordSection.vue';
export { default as ReferenceFailure } from './ReferenceFailure.vue';
export { default as SectionHead } from './SectionHead.vue';
export { useCombinedFailure, type CombinedFailure } from './combinedFailure';
export { useOfferedRecords, type OfferedRecord, type RecordStatus } from './offeredRecords';
export { usePictureUpload, type PictureUpload, type PictureUploadOptions } from './pictureUpload';
export { useChosenRecord, type ChosenRecord } from './chosenRecord';
export {
  useRecordActions, type ActionableRecord, type RecordActions, type RecordActionsOptions,
} from './recordActions';
export { isRefused, useOfferedLabel, useRecordChoice, type RecordChoice } from './recordChoice';
export { useRecordChanges, type FieldChange, type RecordChanges, type RecordChangesOptions } from './recordChanges';
export {
  useRecordDialog, useRecordEditing, type RecordDialogEvents, type RecordDialogOptions, type RecordDialogState,
  type RecordEditing,
} from './recordDialog';
export { useRecordOrder, type OrderListHandle, type RecordOrder, type RecordOrderOptions } from './recordOrder';
export { useRecordPanel, type RecordPanelHandle, type RecordPanelProps, type RecordPanelState } from './recordPanel';
export { useRecordSection, type RecordSection as RecordSectionState, type RecordSectionOptions } from './recordSection';
export { useReferenceList, type ReferenceList } from './referenceList';
