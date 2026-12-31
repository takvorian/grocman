<script setup lang="ts" generic="Row, F extends FilterDefinitions, S extends string">
import { computed, onMounted, provide, ref, useId, watch } from 'vue';
import { isFocusLost, keepingFocus } from '@/shared/composables/focusReturn';
import { keepsContent } from '@/shared/composables/scannerInput';
import { useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiButton, UiIcon, UiLiveRegion, UiMessage } from '@/shared/ui';
import type { FilterDefinitions } from '../filters';
import ListColumnChooser from '../ListColumnChooser.vue';
import ListFilters from '../ListFilters.vue';
import ListPager from '../ListPager.vue';
import ListState from '../ListState.vue';
import { useLoadAnnouncer } from '../loadAnnouncer';
import { ariaSort, sortIcon } from '../sortState';
import { OPEN_EDITOR } from './cellEditor';
import CellHint from './CellHint.vue';
import type { GridColumn } from './columns';
import { HEADER_ROW, SELECT_COLUMN, type CellPosition, type EditableTable } from './editableTable';
import { useGridKeys } from './gridKeys';
import GridRow from './GridRow.vue';

/**
 * W06.1–W06.4: a table whose cells are edited in place, with the search, filters, columns, order and paging of a list
 * (`useListView`). The rows hold what the server sent; the changes lie apart in `useGridEdits`, so turning a page
 * loses none. It is a WAI-ARIA grid: one cell takes part in the Tab order, the arrow keys move between the cells, and
 * the check box and the naming column stay in view while the others scroll.
 *
 * Slots: `tools` beside the column choice, `above` between the toolbar and the table (what is done with a selection).
 */
const props = defineProps<{ grid: EditableTable<Row, F, S> }>();
defineSlots<{ tools?: () => unknown; above?: () => unknown }>();
const { t } = useText();
const messages = useStoredMessages();
const id = useId();
const hintId = `${id}-hint`;
const { list, selection, ready } = props.grid; // the same for the life of the table
const element = props.grid.element;
const announcer = useLoadAnnouncer(list);

/** The rows are not there, or there are none: the table says why in their place. */
const isStateShown = computed(() => !ready.value || props.grid.rows.value.length === 0);
const columnCount = computed(() => props.grid.columns.value.length + 1);
/** The rows need only the part of the grid that knows nothing of the filters. */
const rowGrid = computed(() => props.grid);
const rowColumns = computed(() => props.grid.columns.value as readonly GridColumn<Row>[]);

const headOffset = computed(() => {
  const width = props.grid.columns.value[0]?.width ?? 0;
  return { scrollPaddingInlineStart: `calc(var(--grid-select-width) + ${width}rem + 2px)` };
});

const hasFocus = ref(false);
/** The cell that had the focus when the mouse was pressed: a click on it edits it, the first click only goes there. */
let pressedActive = false;

function positionOf(target: EventTarget | null): CellPosition | undefined {
  const cell = target instanceof Element ? target.closest<HTMLTableCellElement>('th, td') : null;
  const line = cell?.parentElement as HTMLTableRowElement | null | undefined;
  if (cell === null || !line || !element.value?.contains(line) || cell.colSpan > 1) {
    return undefined;
  }
  return { row: line.parentElement?.tagName === 'THEAD' ? HEADER_ROW : line.sectionRowIndex, column: cell.cellIndex };
}

function isEditor(target: EventTarget | null): boolean {
  return target instanceof Element && target.closest('.grid__cell--editing') !== null;
}

function onMousedown(event: MouseEvent): void {
  const cell = event.target instanceof Element ? event.target.closest('th, td') : null;
  pressedActive = cell !== null && document.activeElement === cell;
}

function onClick(event: MouseEvent): void {
  const position = positionOf(event.target);
  if (position === undefined || position.row === HEADER_ROW || isEditor(event.target)) {
    return;
  }
  if (position.column === SELECT_COLUMN) {
    if (event.target instanceof HTMLInputElement) {
      selection.toggle(position.row, event.shiftKey);
    }
    return;
  }
  if (!pressedActive) {
    void props.grid.activate(position);
  } else if (props.grid.columns.value[position.column - 1]?.type === 'boolean') {
    props.grid.toggleBoolean();
  } else {
    props.grid.startEditing();
  }
}

function onFocusin(event: FocusEvent): void {
  hasFocus.value = true;
  const position = positionOf(event.target);
  if (position !== undefined && !isEditor(event.target)) {
    props.grid.focused(position);
  }
}

function onFocusout(event: FocusEvent): void {
  hasFocus.value = event.relatedTarget instanceof Node && element.value?.contains(event.relatedTarget) === true;
}

/**
 * The browser takes the focus from a row it moves (an answer in another order), and tells an open editor that it was
 * left, while the editor itself moves with its row. The table keeps that to itself and gives the focus back.
 */
let arranging = false;
let hadFocus = false;
const arrangement = [props.grid.rows, props.grid.columns, ready];
watch(arrangement, () => {
  arranging = true;
  hadFocus = element.value?.contains(document.activeElement) === true;
}, { flush: 'pre' });
watch(arrangement, () => {
  arranging = false;
  if (hadFocus && isFocusLost()) {
    props.grid.refocus();
  }
  hasFocus.value = element.value?.contains(document.activeElement) === true;
}, { flush: 'post' });

function keepsFocusout(event: FocusEvent): void {
  if (arranging) {
    event.stopPropagation();
  }
}

/**
 * W06.3, W04.4: a hand scan is not typed into a cell. Its first character opens an editor, or goes into the one that is open; the
 * page or its frame, which says that the scan was not used, gives the cells back what they had: no editor, or the one the user had
 * opened, with what stood in it.
 */
const openEditor: { note?: (() => () => void) | undefined } = {};
provide(OPEN_EDITOR, openEditor);
function noteCells(): () => void {
  const { value: edited } = props.grid.editing;
  const restoreEditor = openEditor.note?.();
  return () => {
    if (props.grid.editing.value === edited) {
      restoreEditor?.();
    } else if (edited === undefined) {
      props.grid.cancelEditing();
    }
  };
}
onMounted(() => {
  if (element.value !== null) {
    keepsContent(element.value, noteCells);
  }
});

const useKey = useGridKeys(props.grid);
function onKeydown(event: KeyboardEvent): void {
  if (!isEditor(event.target)) {
    useKey(event);
  }
}

function onPaste(event: ClipboardEvent): void {
  if (!isEditor(event.target)) {
    event.preventDefault();
    props.grid.paste(event.clipboardData?.getData('text/plain') ?? '');
  }
}

function onCopy(event: ClipboardEvent): void {
  const text = isEditor(event.target) || document.getSelection()?.isCollapsed === false ? undefined : props.grid.copyText();
  if (text !== undefined) {
    event.preventDefault();
    event.clipboardData?.setData('text/plain', text);
  }
}

/** The rows with open changes stand in the order they were changed. */
function isSortable(column: GridColumn<Row, S>): boolean {
  return column.sortField !== undefined && !props.grid.changedOnly.value;
}

function sortBy({ sortField }: GridColumn<Row, S>): void {
  if (sortField !== undefined) {
    list.sortBy(sortField);
  }
}

function headTabindex(column: number): 0 | -1 {
  const { active } = props.grid;
  return active.value.row === HEADER_ROW && active.value.column === column ? 0 : -1;
}
</script>

<template>
  <section class="grid">
    <div class="grid__toolbar">
      <ListFilters v-if="!grid.changedOnly.value" :list="list" :id-prefix="id" />
      <p v-else class="grid__changed-only">
        {{ t('web.grid.changedOnly') }}
        <UiButton variant="secondary" :label="t('web.grid.showAll')"
          @click="keepingFocus(() => grid.showChangedOnly(false))" />
      </p>
      <div class="grid__tools">
        <slot name="tools" />
        <ListColumnChooser :list="list" :id-prefix="id" />
      </div>
    </div>
    <UiMessage v-if="list.rememberFailed.value" tone="info" :dismiss-label="t('web.list.dismiss')"
      @dismiss="list.dismissRememberFailure()">
      {{ t('web.list.viewNotSaved') }}
    </UiMessage>
    <UiLiveRegion :announcer="announcer" />
    <slot name="above" />
    <p :id="`${id}-keys`" class="grid__keys">{{ t('web.grid.keys') }}</p>
    <p class="grid__note" role="status">
      {{ grid.note.value === undefined ? '' : messages.text(grid.note.value) }}
    </p>
    <div class="grid__region" :class="{ 'list-state-region': isStateShown }" tabindex="-1" data-focus-home :style="headOffset">
      <table ref="element" data-keeps-content role="grid" :aria-multiselectable="true" class="grid__table"
        :aria-label="t(list.options.title)" :aria-describedby="`${id}-keys`"
        :aria-busy="list.loading.value ? 'true' : 'false'" @mousedown="onMousedown" @click="onClick"
        @focusin="onFocusin" @focusout.capture="keepsFocusout" @focusout="onFocusout" @keydown="onKeydown" @paste="onPaste" @copy="onCopy">
        <colgroup>
          <col class="grid__select-column">
          <col v-for="column in grid.columns.value" :key="column.key" :style="{ width: `${column.width}rem` }">
        </colgroup>
        <thead>
          <tr role="row">
            <th role="columnheader" scope="col" class="grid__cell--select">
              <input data-cell-control type="checkbox" :checked="selection.all.value"
                :indeterminate="selection.ids.value.size > 0 && !selection.all.value"
                :tabindex="headTabindex(SELECT_COLUMN)" :aria-label="t('web.grid.selectAll')"
                @click="selection.toggleAll()">
            </th>
            <th v-for="(column, index) in grid.columns.value" :key="column.key" role="columnheader" scope="col"
              :aria-sort="ariaSort(column, list.sort.value)"
              :tabindex="isSortable(column) ? undefined : headTabindex(index + 1)">
              <button v-if="isSortable(column)" data-cell-control type="button" class="grid__sort"
                :tabindex="headTabindex(index + 1)" @click="sortBy(column)">
                <span>{{ t(column.label) }}</span>
                <UiIcon :name="sortIcon(ariaSort(column, list.sort.value))" />
              </button>
              <template v-else>{{ t(column.label) }}</template>
            </th>
          </tr>
        </thead>
        <tbody>
          <template v-if="ready">
            <GridRow v-for="(row, index) in grid.rows.value" :key="grid.keyOf(row)" :grid="rowGrid" :row="row"
              :columns="rowColumns" :active="grid.active.value.row === index ? grid.active.value.column : undefined"
              :editing="grid.editing.value?.row === grid.keyOf(row) ? grid.editing.value.column : undefined"
              :place="grid.editing.value?.row === grid.keyOf(row) ? index : undefined"
              :typed="grid.editing.value?.row === grid.keyOf(row) ? grid.editing.value.typed : undefined"
              :selected="selection.ids.value.has(grid.keyOf(row))" :locked="grid.locked.value"
              :described-by="hintId" />
          </template>
          <tr v-if="isStateShown" role="row">
            <td role="gridcell" class="grid__state" :colspan="columnCount"><ListState :list="list" /></td>
          </tr>
        </tbody>
      </table>
    </div>
    <CellHint :id="hintId" :grid="grid" :focused="hasFocus" />
    <ListPager v-if="!grid.changedOnly.value && list.status.value === 'ready' && list.rows.value.length > 0"
      :list="list" :id-prefix="id" />
  </section>
</template>

<!-- Not scoped: the rows and editors are components of their own, and a scope attribute on every cell costs time. -->
<style>
.grid {
  --grid-select-width: 2.5rem;

  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.grid__toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--app-space-3);
}

.grid__toolbar > :first-child {
  flex: 1 1 auto;
  min-width: 0;
}

.grid__changed-only {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
  margin: 0;
}

.grid__tools {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  margin-inline-start: auto;
  gap: var(--app-space-2);
}

.grid__keys,
.grid__note {
  margin: 0;
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

/* The line is always there, so that a note moves nothing below it. */
.grid__note {
  min-height: 1.3125rem;
}

.grid__region {
  position: relative;
  max-height: max(20rem, 70vh);
  overflow: auto;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.grid__table {
  width: 1px;
  table-layout: fixed;
  border-collapse: separate;
  border-spacing: 0;
}

.grid__select-column {
  width: var(--grid-select-width);
}

.grid__table[aria-busy='true'] tbody {
  opacity: 0.6;
}

.grid__table :is(th, td) {
  /* what covers the top of the table or of the page: the head, or a bar the page keeps in view */
  scroll-margin-block-start: var(--grid-covered, 3.5rem);
  padding: 0 var(--app-space-2);
  height: 2rem;
  font-weight: 400;
  text-align: start;
  background: var(--app-surface);
  border-block-end: 1px solid var(--app-border);
  border-inline-end: 1px solid var(--app-border);
}

.grid__table thead th {
  position: sticky;
  top: 0;
  z-index: 2;
  height: 3.25rem;
  font-size: 0.8125rem;
  font-weight: 650;
  color: var(--app-text-muted);
  overflow-wrap: anywhere;
  hyphens: auto;
  background: var(--app-background);
}

/* Q-UX-1: the check box and the column that names the row stay in place while the others scroll. */
.grid__table tr > :first-child {
  position: sticky;
  inset-inline-start: 0;
  z-index: 1;
}

.grid__table tr > :nth-child(2) {
  position: sticky;
  inset-inline-start: var(--grid-select-width);
  z-index: 1;
}

.grid__table thead tr > :is(:first-child, :nth-child(2)) {
  z-index: 3;
}

.grid__table .grid__cell--select {
  text-align: center;
}

.grid__cell--select input {
  width: 1.125rem;
  height: 1.125rem;
  vertical-align: middle;
  accent-color: var(--app-selected);
}

.grid__table tbody th {
  font-weight: 600;
}

.grid__text {
  display: block;
  white-space: nowrap;
}

.grid__text--long {
  overflow: hidden;
  text-overflow: ellipsis;
}

.grid__detail {
  display: block;
  font-size: 0.75rem;
  font-weight: 400;
  color: var(--app-text-muted);
  overflow-wrap: anywhere; /* what tells rows apart is never cut off */
}

.grid__table .grid__cell--end {
  text-align: end;
  font-variant-numeric: tabular-nums;
}

.grid__cell--off .grid__text {
  color: var(--app-text-muted);
}

.grid__table .grid__row--selected > * {
  background: color-mix(in srgb, var(--app-selected) 12%, var(--app-surface));
}

.grid__table .grid__cell--blocked {
  background: repeating-linear-gradient(135deg, var(--app-surface) 0 6px, var(--app-background) 6px 12px);
}

/* The columns that only tell the rows apart; the one that names them looks as in every list. */
.grid__table .grid__cell--readonly .grid__text {
  color: var(--app-text-muted);
}

/* The marks differ in shape, not only in colour: a bar at the start for a change, a frame for an error. */
.grid__table .grid__cell--changed {
  font-weight: 650;
  background: color-mix(in srgb, var(--app-nav-marker) 24%, var(--app-surface));
  box-shadow: inset 4px 0 0 var(--app-selected);
}

.grid__table .grid__cell--error {
  box-shadow: inset 0 0 0 2px var(--app-error);
}

.grid__table .grid__cell--conflict {
  outline: 2px dashed var(--app-error);
  outline-offset: -3px;
}

.grid__row--gone .grid__text {
  text-decoration: line-through;
}

.grid__table :is(th, td):focus {
  outline: 2px solid var(--app-focus);
  outline-offset: -2px;
}

.grid__table .grid__cell--editing {
  padding: 0;
}

.grid__sort {
  display: inline-flex;
  align-items: center;
  gap: var(--app-space-1);
  padding: 0;
  font: inherit;
  color: inherit;
  text-align: start;
  background: none;
  border: 0;
  cursor: pointer;
}

.grid__table .grid__state {
  position: static;
  padding: var(--app-space-5) var(--app-space-3);
  color: var(--app-text-muted);
}

.cell-editor__input {
  width: 100%;
  height: 100%;
  min-height: 2rem;
  padding: 0 var(--app-space-2);
  font: inherit;
  font-weight: 400;
  color: var(--app-text);
  background: var(--app-surface);
  border: 0;
  outline: 2px solid var(--app-focus);
  outline-offset: -2px;
}

.cell-editor__list {
  width: max-content;
  max-width: min(24rem, 90vw);
  padding: var(--app-space-1);
  margin: 0;
  overflow-y: auto;
  font-weight: 400;
  color: var(--app-text);
  text-align: start;
  list-style: none;
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: var(--app-radius);
  box-shadow: 0 8px 24px rgb(0 0 0 / 18%);
}

.cell-editor__option {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
  padding: var(--app-space-1) var(--app-space-2);
  border-radius: 4px;
  cursor: pointer;
}

.cell-editor__option--marked {
  outline: 2px solid var(--app-focus);
  outline-offset: -2px;
  background: color-mix(in srgb, var(--app-selected) 12%, var(--app-surface));
}

.cell-editor__none {
  padding: var(--app-space-1) var(--app-space-2);
  color: var(--app-text-muted);
}
</style>
