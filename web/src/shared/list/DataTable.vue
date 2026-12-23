<script setup lang="ts" generic="Row, F extends FilterDefinitions, S extends string, C">
import { computed, useId, watch } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import {
  UiButton, UiIcon, UiLiveRegion, UiMenuButton, UiMessage, useAnnouncer, type IconName, type MenuEntry,
} from '@/shared/ui';
import { alignsEnd, cellText, staysOnOneLine, type CellFormat, type CellValue, type ListColumn } from './columns';
import type { FilterDefinitions } from './filters';
import ListColumnChooser from './ListColumnChooser.vue';
import ListExportStatus from './ListExportStatus.vue';
import ListFilters from './ListFilters.vue';
import ListPager from './ListPager.vue';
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
 */
const props = defineProps<{ list: ListView<Row, F, S, C> }>();
defineSlots<{
  [name: `cell-${string}`]: (scope: { row: Row; value: CellValue; text: string }) => unknown;
  tools?: () => unknown;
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
const hasActions = computed(() => props.list.options.rowActions !== undefined
  && (props.list.options.showRowActions?.() ?? true));
const columnCount = computed(() => columns.value.length + (hasActions.value ? 1 : 0));

function actionsOf(row: Row): readonly MenuEntry[] {
  return props.list.options.rowActions?.(row) ?? [];
}

/** The accessible name of a row's menu: "Actions for <rowName, or the first cell>". */
function actionsLabel(row: Row): string {
  if (props.list.options.rowName !== undefined) {
    return t('web.list.rowActions', [props.list.options.rowName(row)]);
  }
  const first = columns.value[0];
  return t('web.list.rowActions', [first === undefined ? '' : cellText(first, row, cellFormat.value)]);
}
const empty = computed(() => status.value === 'ready' && props.list.rows.value.length === 0);
/** Announced politely after each completed load (screen readers), not while typing; the same count again too. */
const announcer = useAnnouncer();
watch(() => status.value === 'ready' && !props.list.loading.value, (loaded) => {
  if (loaded) {
    announcer.announce(t('web.list.count', [format.number(props.list.total.value)]));
  } else {
    announcer.clear();
  }
}, { immediate: true });

function ariaSort(column: ListColumn<Row, S>): 'ascending' | 'descending' | 'none' | undefined {
  if (column.sortField === undefined) {
    return undefined;
  }
  const sort = props.list.sort.value;
  if (sort?.field !== column.sortField) {
    return 'none';
  }
  return sort.direction === 'asc' ? 'ascending' : 'descending';
}

function sortIcon(column: ListColumn<Row, S>): IconName {
  const state = ariaSort(column);
  return state === 'ascending' ? 'sortAscending' : state === 'descending' ? 'sortDescending' : 'sortable';
}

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
        <ListColumnChooser :list="list" :id-prefix="id" />
        <UiButton
          variant="secondary"
          icon="download"
          :label="t('web.list.export')"
          :disabled="list.exporting.status === 'running' || status !== 'ready'"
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
    <div class="data-table__region" role="region" :aria-labelledby="captionId" tabindex="0" data-focus-home>
      <table class="data-table__table" :class="{ 'data-table__table--compact': list.options.compact }"
        :aria-busy="list.loading.value ? 'true' : 'false'">
        <caption :id="captionId" class="visually-hidden">{{ t(list.options.title) }}</caption>
        <thead>
          <tr>
            <th v-for="column in columns" :key="column.key" scope="col" :class="cellClass(column)"
              :aria-sort="ariaSort(column)">
              <button v-if="column.sortField !== undefined" type="button" class="data-table__sort"
                @click="list.sortBy(column.sortField)">
                <span>{{ t(column.label, column.labelArgs) }}</span>
                <UiIcon :name="sortIcon(column)" />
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
            <tr v-for="row in list.rows.value" :key="list.options.rowKey(row)"
              :class="{ 'data-table__row--selected': list.options.isSelected?.(row) }">
              <component :is="index === 0 ? 'th' : 'td'" v-for="(column, index) in columns" :key="column.key"
                :scope="index === 0 ? 'row' : undefined" :class="cellClass(column)">
                <div :class="contentClass(column)" :style="contentStyle(column)">
                  <slot :name="`cell-${column.key}`" :row="row" :value="column.value(row)"
                    :text="cellText(column, row, cellFormat)">
                    {{ cellText(column, row, cellFormat) || '–' }}
                  </slot>
                </div>
              </component>
              <td v-if="hasActions" class="data-table__actions">
                <UiMenuButton v-if="actionsOf(row).length > 0" :id="`${id}-actions-${list.options.rowKey(row)}`"
                  :label="actionsLabel(row)" :entries="actionsOf(row)"
                  :disabled="list.options.rowActionsDisabled?.()">
                  <UiIcon name="more" />
                </UiMenuButton>
              </td>
            </tr>
          </template>
          <tr v-if="status !== 'ready' || empty" class="data-table__state">
            <td :colspan="columnCount">
              <span v-if="status === 'starting'">{{ t('web.list.loading') }}</span>
              <span v-else-if="status === 'error'" class="data-table__failure">
                <span role="alert">{{ list.failure.value ?? t('web.list.loadFailed') }}</span>
                <UiButton variant="secondary" icon="reload" :label="t('web.list.retry')"
                  @click="keepingFocus(() => list.reload())" />
              </span>
              <span v-else-if="list.narrowed.value" class="data-table__failure">
                {{ t('web.list.noMatch') }}
                <UiButton variant="secondary" icon="resetFilters" :label="t('web.list.resetFilters')"
                  @click="keepingFocus(() => list.resetFilters())" />
              </span>
              <span v-else>{{ t('web.list.empty') }}</span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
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

/* Q-UX-1: the first column names the row and stays in place while the others scroll. */
tr > :first-child {
  position: sticky;
  left: 0;
  z-index: 1;
  border-right: 1px solid var(--app-border);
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

.data-table__state td {
  position: static;
  padding: var(--app-space-5) var(--app-space-3);
  text-align: center;
  color: var(--app-text-muted);
  border-right: 0;
}

.data-table__failure {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: var(--app-space-3);
}
</style>
