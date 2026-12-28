/**
 * W00.6, Q-UX-2: the list building block. A list page calls `useListView({ viewKey, title, columns, load, … })` and
 * renders `<DataTable :list="list">`; see CLAUDE.md, "How to build a list page".
 */
export { loadAllPages } from './allPages';
export { default as DataTable } from './DataTable.vue';
export type { Arrangement, Arrangements } from './arrangement';
export type { RowMarks } from './rowMarks';
export {
  alignsEnd, cellText, columnType, listColumns, type CellValue, type ColumnType, type ListColumn,
} from './columns';
export {
  booleanFilter, choiceFilter, dateRangeFilter, isRecordId, multiChoiceFilter, numberRangeFilter, recordFilter, textFilter,
  type BooleanFilter,
  type ChoiceFilter, type DateRange, type DateRangeFilter, type FilterDefinitions, type FilterValues, type ListFilter,
  type FoundRecords, type MultiChoiceFilter, type NumberRange, type NumberRangeFilter, type RecordFilter, type TextFilter,
} from './filters';
export type { PresetNames, PresetQuery, PresetSource } from './preset';
export { comparisonKey } from './comparisonKey';
export { containsText, pageLocally, type LocalPageOptions } from './localPage';
export {
  DEFAULT_PAGE_SIZES, EXPORT_REQUEST_TIMEOUT_MS, EXPORT_ROW_LIMIT, listHeaders, MAX_PAGE_SIZE, pageParams,
  SAVE_DELAY_MS, SEARCH_DELAY_MS, useListView, VIEW_WAIT_MS,
  type ListLoader, type ListQuery, type ListView, type ListViewOptions, type Page, type SubRowsOnDemand,
} from './useListView';
export {
  useInlineEditing, type CellEdit, type InlineEditing, type InlineEditingOptions,
} from './useInlineEditing';
export type { ColumnSet, SortOrder } from './viewState';
export { flushViewSaves } from './viewMemory';
