/**
 * W06, FM-P-7: the editable table: a list (`useListView`) whose cells are edited like those of a spreadsheet and saved
 * together. A page declares `gridColumns<Row>()([...])`, holds the changes in `useGridEdits`, joins both with
 * `useEditableTable` and renders `<EditableTable :grid>`, with `<ColumnSets>`, `<SetFieldBar>` and `<GridProblems>`
 * around it. Saving is the page's: it sends `edits.changed` and hands the answer to `accept`, `answered`, `rebase` or
 * `markGone`. Apart from `@/shared/list`, so that ordinary lists do not load it. Example
 * `features/products/ProductBulkView.vue`.
 */
export { asListColumns, gridColumns, isInvalidInput, sameValue, type CellBlock, type GridColumn, type GridOption,
  type GridValue, type InvalidInput, type ReadCell } from './columns';
export { default as ColumnSets } from './ColumnSets.vue';
export { default as EditableTable } from './EditableTable.vue';
export { useEditableTable, type EditableTable as EditableTableState, type EditableTableOptions } from './editableTable';
export { useGridEdits, type CellChange, type CellRef, type GridEdits, type GridEditsOptions, type RowState } from './edits';
export { default as GridProblems } from './GridProblems.vue';
export { default as SetFieldBar } from './SetFieldBar.vue';
