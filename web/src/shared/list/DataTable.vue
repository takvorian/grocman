<script setup lang="ts" generic="Row, F extends FilterDefinitions, S extends string, C">
import { computed, useId } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import {
  UiButton, UiCheckbox, UiIcon, UiLiveRegion, UiMenuButton, UiMessage, UiSegmented, type MenuAction, type MenuEntry,
} from '@/shared/ui';
import { alignsEnd, cellText, staysOnOneLine, type CellFormat, type CellValue, type ListColumn } from './columns';
import type { FilterDefinitions } from './filters';
import ListColumnChooser from './ListColumnChooser.vue';
import ListExportStatus from './ListExportStatus.vue';
import ListFilters from './ListFilters.vue';
import ListPager from './ListPager.vue';
import ListState from './ListState.vue';
import { useLoadAnnouncer } from './loadAnnouncer';
import { useRowUnfolding } from './rowUnfolding';
import { ariaSort, sortIcon, type AriaSort } from './sortState';
import type { ListView } from './useListView';

/**
 * W00.6, Q-UX-2: a list page's table with search, filters, column choice, CSV export, sorting by the column heads and
 * paging; its state lives in `useListView`. A real `<table>`: the first column heads its row, the column heads carry
 * `aria-sort`, and their sort buttons are reached with Tab. Below the width of its columns the table scrolls inside
 * its own region (reachable by keyboard) and the first column stays in place (Q-UX-1, 768 px).
 *
 * Slots: `cell-<key>` ({ row, value, text }) changes how one column's cells look (the export still writes `value`);
 * `tools` adds buttons next to "columns" and "export". `rowActions` of the list add a last column with a menu per row
 * (`showRowActions` takes it away, e.g. without the permission to change), named after the first column or `rowName`;
 * `isSelected` highlights the row whose record the page shows beside the list.
 *
 * What a list may have besides (W03; without the option nothing of it is there): `rowButtons`, the most frequent actions as
 * buttons before the menu; `subRows`, rows that unfold below their row (`subRowsOnDemand`: read when they unfold);
 * `canMark`, a check box per row and above the table the number of marked rows with the slot `marks` ({ rows }) for what can be done with them; `arrangements`, a switch between
 * ways to show the records. The slot `summary` stands below the rows, for sums the server gives.
 */
const props = defineProps<{ list: ListView<Row, F, S, C> }>();
defineSlots<{
  [name: `cell-${string}`]: (scope: { row: Row; value: CellValue; text: string }) => unknown;
  tools?: () => unknown;
  marks?: (scope: { rows: readonly Row[] }) => unknown;
  summary?: () => unknown;
}>();
const { t } = useText();
const format = useFormat();
const id = useId();
const captionId = `${id}-caption`;

const columns = computed(() => props.list.visibleColumns.value);
const cellFormat = computed<CellFormat>(() => ({
  number: format.number, price: format.price, date: format.date, dateTime: format.dateTime,
  yes: t('web.list.yes'), no: t('web.list.no'),
}));
const status = computed(() => props.list.status.value);
const hasActions = computed(() => (props.list.options.rowActions ?? props.list.options.rowButtons) !== undefined
  && (props.list.options.showRowActions?.() ?? true));
const unfolding = useRowUnfolding(props.list);
const { lines } = unfolding;
const canMark = computed(() => props.list.options.canMark?.() ?? false);
/** The column before the first one, for check boxes and the buttons that unfold. */
const hasLead = computed(() => canMark.value
  || (props.list.options.subRows ?? props.list.options.subRowsOnDemand) !== undefined);
/** What the button that unfolds a row says. */
const unfoldLabel = (row: Row): string => props.list.options.subRowsOnDemand?.label?.(row)
  ?? t('web.list.subRows', [nameOf(row)]);
const columnCount = computed(() => columns.value.length + (hasActions.value ? 1 : 0) + (hasLead.value ? 1 : 0));
const arrangements = computed(() => props.list.options.arrangements);
const arrangementOptions = computed(() => (arrangements.value?.options ?? [])
  .map(({ value, label }) => ({ value, label: t(label) })));

function actionsOf(row: Row): readonly MenuEntry[] {
  return props.list.options.rowActions?.(row) ?? [];
}

function buttonsOf(row: Row): readonly MenuAction[] {
  return props.list.options.rowButtons?.(row) ?? [];
}

/** What the controls of a row call it: `rowName`, or the first cell. */
function nameOf(row: Row): string {
  const first = columns.value[0];
  return props.list.options.rowName?.(row) ?? (first === undefined ? '' : cellText(first, row, cellFormat.value));
}
const empty = computed(() => status.value === 'ready' && props.list.rows.value.length === 0);
const announcer = useLoadAnnouncer(props.list);
const sortOf = (column: ListColumn<Row, S>): AriaSort | undefined => ariaSort(column, props.list.sort.value);

/** The width that limits a column's content; a value on one line has none. */
function widthOf(column: ListColumn<Row, S>): ListColumn<Row, S>['width'] {
  return staysOnOneLine(column) ? undefined : column.width;
}

function contentStyle(column: ListColumn<Row, S>): { minWidth: string; maxWidth: string } | undefined {
  const width = widthOf(column);
  return width === undefined ? undefined : { minWidth: `${width.min}rem`, maxWidth: `${width.max}rem` };
}

function contentClass(column: ListColumn<Row, S>): string | undefined {
  if (staysOnOneLine(column)) {
    return 'data-table__content--single-line';
  }
  return widthOf(column) === undefined ? undefined : 'data-table__content--limited';
}

function cellClass(column: ListColumn<Row, S>): string | undefined {
  return alignsEnd(column) ? 'data-table__cell--end' : undefined;
}
</script>

<template>
  <!-- One landmark per list: the scrolling region below carries the name; this section has none, so it is none. -->
  <section class="data-table">
    <div class="data-table__toolbar">
      <ListFilters :list="list" :id-prefix="id" />
      <div class="data-table__tools">
        <slot name="tools" />
        <UiSegmented v-if="arrangements !== undefined" class="data-table__arrangements" :label="t(arrangements.label)"
          :options="arrangementOptions" :model-value="list.arrangement.value ?? ''"
          @update:model-value="list.setArrangement" />
        <ListColumnChooser :list="list" :id-prefix="id" />
        <UiButton
          variant="secondary"
          icon="download"
          :label="t('web.list.export')"
          :busy="list.exporting.status === 'running'"
          :disabled="status !== 'ready'"
          @click="keepingFocus(() => list.exportCsv())"
        />
      </div>
    </div>
    <ListExportStatus :list="list" />
    <UiMessage v-if="list.rememberFailed.value" class="data-table__notice" tone="info"
      :dismiss-label="t('web.list.dismiss')" @dismiss="list.dismissRememberFailure()">
      {{ t('web.list.viewNotSaved') }}
    </UiMessage>
    <UiLiveRegion :announcer="announcer" />
    <div v-if="canMark" class="data-table__marks" role="group" :aria-label="t('web.list.marks')" tabindex="-1"
      data-focus-home>
      <span role="status">{{ t('web.list.marked', [format.number(list.marks.rows.value.length)]) }}</span>
      <template v-if="list.marks.rows.value.length > 0">
        <slot name="marks" :rows="list.marks.rows.value" />
        <UiButton variant="quiet" icon="close" :label="t('web.list.clearMarks')"
          @click="keepingFocus(() => list.marks.clear())" />
      </template>
    </div>
    <div class="data-table__region" :class="{ 'data-table__region--state': status !== 'ready' || empty }" role="region" :aria-labelledby="captionId" tabindex="0" data-focus-home>
      <table class="data-table__table" :class="{ 'data-table__table--compact': list.options.compact }"
        :aria-busy="list.loading.value ? 'true' : 'false'">
        <caption :id="captionId" class="visually-hidden">{{ t(list.options.title) }}</caption>
        <thead>
          <tr>
            <!-- a cell without content is no head: only the check box makes it one -->
            <component :is="canMark ? 'th' : 'td'" v-if="hasLead" class="data-table__lead"
              :scope="canMark ? 'col' : undefined">
              <UiCheckbox v-if="canMark" :id="`${id}-mark-all`" class="data-table__mark" label-hidden
                :label="t('web.list.markAll')" :model-value="list.marks.all.value"
                :disabled="status !== 'ready' || list.rows.value.length === 0" @update:model-value="list.marks.setAll" />
            </component>
            <th v-for="column in columns" :key="column.key" scope="col" :class="cellClass(column)"
              :aria-sort="sortOf(column)">
              <button v-if="column.sortField !== undefined" type="button" class="data-table__sort"
                @click="list.sortBy(column.sortField)">
                <span>{{ t(column.label, column.labelArgs) }}</span>
                <UiIcon :name="sortIcon(sortOf(column))" />
              </button>
              <template v-else>{{ t(column.label, column.labelArgs) }}</template>
            </th>
            <th v-if="hasActions" scope="col" class="data-table__actions">
              <span class="visually-hidden">{{ t('web.list.actionsColumn') }}</span>
            </th>
          </tr>
        </thead>
        <tbody>
          <template v-if="status === 'ready'">
            <template v-for="line in lines" :key="line.key">
              <tr :class="{ 'data-table__row--selected': list.options.isSelected?.(line.row),
                'data-table__row--sub': line.isSubRow }">
                <td v-if="hasLead" class="data-table__lead">
                  <span class="data-table__lead-controls">
                    <UiCheckbox v-if="canMark" :id="`${id}-mark-${line.key}`" class="data-table__mark" label-hidden
                      :label="t('web.list.mark', [nameOf(line.row)])" :model-value="list.marks.isMarked(line.row)"
                      @update:model-value="list.marks.setMarked(line.row, $event)" />
                    <button v-if="line.unfolds" type="button" class="data-table__unfold"
                      :aria-expanded="line.isUnfolded ? 'true' : 'false'" :aria-label="unfoldLabel(line.row)"
                      @click="unfolding.toggle(line)">
                      <UiIcon :name="line.isUnfolded ? 'expand' : 'nextPage'" />
                    </button>
                  </span>
                </td>
                <component :is="index === 0 ? 'th' : 'td'" v-for="(column, index) in columns" :key="column.key"
                  :scope="index === 0 ? 'row' : undefined" :class="cellClass(column)">
                  <div :class="contentClass(column)" :style="contentStyle(column)">
                    <slot :name="`cell-${column.key}`" :row="line.row" :value="column.value(line.row)"
                      :text="cellText(column, line.row, cellFormat)">
                      {{ cellText(column, line.row, cellFormat) || '–' }}
                    </slot>
                  </div>
                </component>
                <td v-if="hasActions" class="data-table__actions">
                  <UiButton v-for="action in buttonsOf(line.row)" :key="action.id" class="data-table__button" variant="quiet"
                    :icon="action.icon" :aria-label="t('web.list.rowButton', [action.label, nameOf(line.row)])"
                    :tooltip="action.label" :blocked="list.options.rowActionsDisabled?.()" @click="action.select()" />
                  <UiMenuButton v-if="actionsOf(line.row).length > 0" :id="`${id}-actions-${line.key}`"
                    :label="t('web.list.rowActions', [nameOf(line.row)])" :entries="actionsOf(line.row)"
                    :disabled="list.options.rowActionsDisabled?.()">
                    <UiIcon name="more" />
                  </UiMenuButton>
                </td>
              </tr>
              <tr v-if="line.below !== undefined" class="data-table__row--below">
                <td :colspan="columnCount">
                  <span v-if="line.below === 'loading'" role="status">{{ t('web.list.loading') }}</span>
                  <template v-else>
                    <span role="alert">{{ t('web.list.subRowsFailed') }}</span>
                    <UiButton variant="secondary" icon="reload" :label="t('web.list.retry')"
                      @click="keepingFocus(() => unfolding.retry(line))" />
                  </template>
                </td>
              </tr>
            </template>
          </template>
          <tr v-if="status !== 'ready' || empty" class="data-table__state">
            <td :colspan="columnCount">
              <div class="data-table__state-text"><ListState :list="list" /></div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <div v-if="$slots.summary && status === 'ready'" class="data-table__summary"><slot name="summary" /></div>
    <ListPager v-if="status === 'ready' && !empty" :list="list" :id-prefix="id" />
  </section>
</template>

<style scoped>
.data-table {
  display: flex;
  flex-direction: column;
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.data-table__toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--app-space-3);
  margin-bottom: var(--app-space-3);
}

/* The filters stand beside the tools while all of them fit on one line, else above them with the whole width. */
.data-table__toolbar > :first-child {
  flex: 1 1 auto;
  min-width: 0;
}

.data-table__tools {
  display: flex;
  flex-wrap: wrap;
  margin-inline-start: auto;
  gap: var(--app-space-2);
}

.data-table__notice {
  margin-bottom: var(--app-space-3);
}

.data-table__region {
  /* The containing block of absolutely placed content (.visually-hidden): else it escapes the scroller (W00.6). */
  position: relative;
  overflow-x: auto;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.data-table__table {
  width: 100%;
  border-collapse: separate;
  border-spacing: 0;
}

.data-table__table[aria-busy='true'] tbody {
  opacity: 0.6;
}

th,
td {
  padding: var(--app-space-2) var(--app-space-3);
  text-align: start;
  vertical-align: top;
  border-bottom: 1px solid var(--app-border);
  background: var(--app-surface);
}

thead th {
  font-size: 0.8125rem;
  font-weight: 650;
  color: var(--app-text-muted);
  white-space: nowrap;
  background: var(--app-background);
}

.data-table__table--compact :is(th, td) {
  padding-inline: 0.375rem;
}

.data-table__table--compact .data-table__actions {
  padding-inline: 0;
}

/* Up to six of them stand in a row, which has to fit a window of 1280 px beside the columns. */
.data-table__table--compact .data-table__button {
  width: 2rem;
  padding-inline: 0;
}

.data-table__table--compact thead th {
  white-space: normal;
  vertical-align: bottom;
}

/* Where the width is short, the sort symbol goes below the word instead of widening the column ("Bezeichnung"). */
.data-table__table--compact .data-table__sort {
  flex-wrap: wrap;
  text-align: start;
}

/* the head of a number column ends where its numbers end, also on several lines */
.data-table__cell--end .data-table__sort {
  justify-content: flex-end;
  text-align: end;
}

/* A column with a `width` may break inside a word, so its smallest width is that of the column definition. */
.data-table__content--limited {
  overflow-wrap: anywhere;
}

.data-table__content--single-line {
  white-space: nowrap;
}

tbody th {
  font-weight: 600;
}

/* Only a hint for the eye: the page marks the selected row's link with aria-current. */
.data-table__row--selected > * {
  background: color-mix(in srgb, var(--app-selected) 12%, var(--app-surface));
}

tbody tr:last-child > * {
  border-bottom: 0;
}

.data-table__marks {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
  min-height: 2.75rem;
  margin-bottom: var(--app-space-2);
  color: var(--app-text-muted);
}

.data-table__arrangements {
  align-self: center;
}

.data-table__summary {
  margin-top: var(--app-space-3);
}

/* W03.2: what belongs to the row above is set in from it. */
.data-table__row--sub > :is(th, td) {
  background: color-mix(in srgb, var(--app-background) 55%, var(--app-surface));
}

.data-table__row--sub > th {
  padding-inline-start: var(--app-space-5);
  font-weight: 400;
}

.data-table__lead-controls {
  display: flex;
  align-items: center;
  gap: var(--app-space-1);
}

.data-table__unfold {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 1.75rem;
  height: 1.75rem;
  padding: 0;
  color: inherit;
  background: none;
  border: 0;
  border-radius: var(--app-radius);
  cursor: pointer;
}

.data-table__unfold:hover {
  background: var(--app-background);
}

/* Q-UX-1: the first column names the row and stays in place while the others scroll. */
tr > :first-child {
  position: sticky;
  left: 0;
  z-index: 1;
  border-right: 1px solid var(--app-border);
}

thead td {
  background: var(--app-background);
}

/* The column before it has a fixed width and stays in place with it. */
tr > .data-table__lead:first-child {
  width: 4rem;
  min-width: 4rem;
  max-width: 4rem;
  padding-inline: var(--app-space-2) 0;
  border-right: 0;
}

.data-table__lead + * {
  position: sticky;
  left: 4rem;
  z-index: 1;
  border-right: 1px solid var(--app-border);
}

/* Q-UX-1, 360 px: only the name stays, or there is no room to scroll the others through. */
@media (max-width: 479px) {
  tr > .data-table__lead:first-child {
    position: static;
  }

  .data-table__lead + * {
    left: 0;
  }
}

.data-table__cell--end {
  text-align: end;
  font-variant-numeric: tabular-nums;
}

.data-table__actions {
  width: 1%;
  text-align: end;
  white-space: nowrap;
}

.data-table__sort {
  display: inline-flex;
  align-items: center;
  gap: var(--app-space-1);
  padding: 0;
  font: inherit;
  color: inherit;
  background: none;
  border: 0;
  cursor: pointer;
}

.data-table__row--below td {
  position: static;
  max-width: none;
  border-right: 0;
  color: var(--app-text-muted);
}

/* Loading, a failure and an empty list are read where the region stands, however wide the heads of the columns are. */
.data-table__region--state {
  container-type: inline-size;
}

.data-table__state-text {
  position: sticky;
  left: var(--app-space-3);
  box-sizing: border-box;
  width: calc(100cqi - 2 * var(--app-space-3));
}

.data-table__state td {
  position: static;
  padding: var(--app-space-5) var(--app-space-3);
  text-align: center;
  color: var(--app-text-muted);
  border-right: 0;
}
</style>
