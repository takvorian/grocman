<script setup lang="ts">
import { computed, nextTick, shallowRef, watch } from 'vue';
import { api, call, callForFile, requestTimeout } from '@/api';
import { stockChanged, useStockBooking } from '@/shared/booking';
import { JOURNAL_ROUTE } from '@/shared/booking/reversal';
import { isFocusLost, rememberFocus } from '@/shared/composables/focusReturn';
import type { PageAccess } from '@/shared/composables/pageAccess';
import { confirmLeave } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import {
  DataTable, EXPORT_REQUEST_TIMEOUT_MS, listColumns, listHeaders, pageParams, useListView, type PresetSource,
} from '@/shared/list';
import { ReferenceFailure } from '@/shared/record';
import { UiBadge, UiColorMarker, UiIcon, UiMessage } from '@/shared/ui';
import { loadTransaction } from './journalApi';
import { ADDRESS_NAMES, inLatestFirst, journalParams, useJournalFilters } from './journalFilters';
import { hasBefore, isRecordedLater, lineId, lineOf, LIST_ID, partsOf, type JournalLine } from './journalLines';
import JournalReference from './JournalReference.vue';
import JournalStruck from './JournalStruck.vue';
import JournalSummary from './JournalSummary.vue';
import { useJournalTexts } from './journalTexts';
import { useJournalSums } from './journalTotals';
import { useLeftNotice } from './leftNotice';
import ReversalDialog from './ReversalDialog.vue';
import { TYPE_ICONS } from './typeIcons';

/**
 * W21, FM-BK-18, FM-BK-3: the bookings of the stock, a line per row, with their sums. List, sums and file ask the server with the same
 * filters; nothing is added up here. One instance per booking shown alone (`JournalView`). W04.6: with `productId` the
 * bookings of this product; its filters are not remembered.
 */
const props = defineProps<{
  access: PageAccess;
  preset?: PresetSource;
  transactionId?: number | undefined;
  productId?: number;
}>();
const emit = defineEmits<{
  /** How many rows there are; `isFiltered`: only some of what the list is about (`productId`, `transactionId`). */
  counted: [rows: number, isFiltered: boolean];
  /** FM-BK-4: there is no booking `transactionId`. */
  missing: [];
}>();
const CSV = 'text/csv';
const PRODUCT_ROUTE = 'product';
const { t } = useText();
const format = useFormat();
const texts = useJournalTexts();
const sums = useJournalSums();
const sayElsewhere = useLeftNotice(props.access);
const { filters, choices } = useJournalFilters(props.access, props);

/** W21.4: the pages of the products can be opened. */
const leadsToProducts = (): boolean => props.access.leadsTo(PRODUCT_ROUTE, { id: 1 });
/** W04.6: who sees the journal of a product need not be allowed to open the journal itself. */
const leadsToJournal = (): boolean => props.access.leadsTo(JOURNAL_ROUTE);

/** W21.2: stands below the user, where it takes no width, unless it has its own column. */
const sourceOf = ({ source }: JournalLine): string => t(enumKey('BookingSource', source));

/**
 * The smallest widths, together with the columns that stay on one line and the button of a reversal, fit a window of 1280 px beside the
 * navigation: from there on no word widens the table (see the styles); an amount, which stays on one line, still can.
 */
const columns = listColumns<JournalLine>()([
  { key: 'occurredAt', label: textKey('web.journal.time'), type: 'dateTime', value: ({ occurredAt }) => occurredAt,
    sortField: 'occurredAt', hideable: false },
  { key: 'createdAt', label: textKey('web.journal.recordedColumn'), type: 'dateTime', value: ({ createdAt }) => createdAt,
    sortField: 'createdAt', hiddenByDefault: true },
  { key: 'type', label: textKey('web.journal.type'), value: texts.type, sortField: 'type', width: { min: 7, max: 11 } },
  { key: 'key', label: textKey('web.journal.key'), value: ({ key }) => key?.name, width: { min: 5, max: 9 } },
  { key: 'product', label: textKey('web.journal.product'), value: ({ booking }) => booking.product.name,
    sortField: 'product', width: { min: 7, max: 14 } },
  { key: 'amount', label: textKey('web.journal.amount'), value: texts.moved, sortField: 'amount', singleLine: true },
  { key: 'location', label: textKey('web.journal.location'), value: texts.location, sortField: 'location',
    width: { min: 5, max: 10 } },
  { key: 'reference', label: textKey('web.journal.reference'), value: (line) => texts.reference(line).join(', '),
    width: { min: 7.25, max: 14 } },
  { key: 'user', label: textKey('web.journal.user'), value: texts.user, width: { min: 4, max: 9 } },
  { key: 'source', label: textKey('web.journal.source'), value: sourceOf, sortField: 'source',
    hiddenByDefault: true },
]);

const journal = useListView({
  viewKey: props.productId === undefined ? 'journal.list' : 'products.journal',
  title: textKey('web.journal.title'),
  columns,
  compact: true,
  rowKey: ({ lineKey }) => lineKey,
  rowName: texts.name,
  isSelected: ({ transactionId }) => transactionId === props.transactionId,
  defaultSort: { field: 'occurredAt', direction: 'desc' },
  subRowsOnDemand: {
    has: ({ transactionRows, isPart }) => transactionRows > 1 && !isPart,
    load: async (line, signal) => partsOf(line, (await loadTransaction(line.transactionId, signal)).rows),
    label: (line) => t('web.journal.otherRows', [texts.name(line)]),
  },
  rowButtons: (line) => (line.reversible && !line.isPart
    ? [{ kind: 'action', id: 'reverse', label: t('web.journal.reversal.action'), icon: 'undo', select: () => open(line) }] : []),
  showRowActions: () => props.access.holdsAny(['STOCK_REVERSE']),
  filters,
  rememberFilters: props.productId === undefined,
  preset: () => props.preset ?? {},
  presetNames: ADDRESS_NAMES,
  async load(query, signal) {
    const params = journalParams(query.filters, props);
    sums.follow(params);
    const page = await call(api.listStockJournal({ query: { ...pageParams(query), sort: inLatestFirst(query.sort), ...params }, signal,
      headers: listHeaders(query) }));
    if (!signal.aborted) {
      sums.shown(params);
      emit('counted', page.totalElements, Object.values(journalParams(query.filters, {})).some((value) => value !== undefined));
      if (props.transactionId !== undefined && page.totalElements === 0 && !journal.filtersSet.value) {
        emit('missing');
      }
    }
    return { ...page, content: page.content.map(lineOf) };
  },
  exportFile: async (query, signal) => (await callForFile(api.exportStockJournal({
    query: { sort: inLatestFirst(query.sort), ...journalParams(query.filters, props) }, parseAs: 'blob', signal,
    headers: requestTimeout(EXPORT_REQUEST_TIMEOUT_MS) }), CSV)).file,
});

const sourceBelowUser = computed(() => !journal.isVisible('source'));

/** The last reading after a change of the stock. */
let reading: Promise<unknown> = Promise.resolve();
useStockBooking(() => {
  sums.outdate();
  const read = journal.reload();
  reading = read;
  return read;
});

/** The line whose booking is being reversed, and what was reversed last. */
const reversing = shallowRef<JournalLine>();
const reversed = shallowRef<JournalLine>();
/** Another address shows another list: what was reversed was said beside the one before, and the focus may go with its row. */
watch(() => props.preset, () => {
  reversed.value = undefined;
  const restore = rememberFocus();
  const stop = watch(journal.loading, (isLoading) => {
    if (!isLoading) {
      stop();
      void restore();
    }
  });
});

/** Where that line is, or was last, in the list. */
let place = 0;
watch(journal.rows, (rows) => {
  const index = rows.findIndex(({ lineKey }) => lineKey === reversing.value?.lineKey);
  place = index < 0 ? place : index;
});

function open(line: JournalLine): void {
  place = journal.rows.value.findIndex(({ lineKey }) => lineKey === line.lineKey);
  reversed.value = undefined;
  reversing.value = line;
}

/**
 * The dialog goes. Q-UX-1: a booking that was reversed, here or by someone else, has lost its button: the focus is then on its
 * line, or on the one that took its place when the filters hide it.
 */
async function close(line: JournalLine): Promise<void> {
  reversing.value = undefined;
  await reading;
  await nextTick();
  if (isFocusLost()) {
    const rows = journal.rows.value;
    const next = rows.find(({ lineKey }) => lineKey === line.lineKey) ?? rows[Math.min(place, rows.length - 1)];
    // the rows are not on the page when they could not be read again
    ((next === undefined ? null : document.getElementById(lineId(next))) ?? document.getElementById(LIST_ID))?.focus();
  }
}

/** W00.8: no confirmation with "undo", because a reversal cannot be undone. @param isLeaving the user goes elsewhere meanwhile. */
async function done(line: JournalLine, isLeaving: boolean): Promise<void> {
  if (isLeaving) {
    sayElsewhere({ key: textKey('web.journal.reversal.doneElsewhere'), args: texts.nameArguments(line) }, 'information');
  } else {
    reversed.value = line;
  }
  stockChanged();
  await close(line);
}

/**
 * W00.7: another address of the page (Back, a link) shows another list and takes an open dialog along: only after a
 * reversal under way has its answer and what was entered may go, as when the page is left. The page asks
 * (`onBeforeRouteUpdate`).
 */
async function confirmDiscard(): Promise<boolean> {
  if (reversing.value === undefined) {
    return true;
  }
  const goes = await confirmLeave();
  if (goes) {
    reversing.value = undefined;
  }
  return goes;
}
defineExpose({ confirmDiscard });

const isWanted = ({ transactionId, isPart }: JournalLine): boolean => !isPart && transactionId === props.transactionId;
const isReversed = ({ reversedByTransactionId }: JournalLine): boolean => reversedByTransactionId !== undefined;
</script>

<template>
  <div class="journal">
    <ReferenceFailure :list="choices.failure" :text="t('web.journal.filterFailed', [choices.failedLabels.value])"
      :next-field="LIST_ID" />
    <UiMessage v-if="reversed !== undefined" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="reversed = undefined">
      {{ t('web.journal.reversal.done', [texts.name(reversed)]) }}
    </UiMessage>
    <DataTable :id="LIST_ID" tabindex="-1" :list="journal">
      <template #cell-occurredAt="{ row, text }">
        <span :id="lineId(row)" tabindex="-1" class="journal__line">
          <JournalStruck :struck="isReversed(row)">{{ text }}</JournalStruck>
          <span v-if="isWanted(row)" class="visually-hidden">{{ t('web.journal.one.wanted') }}</span>
        </span>
        <div v-if="isRecordedLater(row)" class="journal__muted">
          {{ t('web.journal.recorded', [format.dateTime(row.createdAt)]) }}
        </div>
      </template>
      <template #cell-type="{ row, text }">
        <UiBadge :tone="row.type === 'SPOIL' ? 'warning' : 'neutral'">
          <span class="journal__type"><UiIcon :name="TYPE_ICONS[row.type]" />{{ text }}</span>
        </UiBadge>
        <UiBadge v-if="isReversed(row)" tone="muted">{{ t('web.journal.reversed') }}</UiBadge>
      </template>
      <template #cell-key="{ row: { key } }">
        <UiColorMarker v-if="key !== undefined" :color="key.color" :label="key.name" wraps />
        <template v-else>–</template>
      </template>
      <template #cell-product="{ row }">
        <JournalStruck :struck="isReversed(row)">
          <RouterLink v-if="leadsToProducts()" :to="{ name: PRODUCT_ROUTE, params: { id: row.booking.product.id } }">
            {{ row.booking.product.name }}
          </RouterLink>
          <template v-else>{{ row.booking.product.name }}</template>
        </JournalStruck>
        <div v-if="row.booking.stateFrom !== undefined || row.booking.stateTo !== undefined" class="journal__states">
          <template v-if="row.booking.stateFrom?.id !== row.booking.stateTo?.id && hasBefore(row)">
            <UiColorMarker v-if="row.booking.stateFrom !== undefined" :color="row.booking.stateFrom.color"
              :label="row.booking.stateFrom.name" wraps />
            <span v-else>{{ t('web.journal.withoutState') }}</span>
            <UiIcon name="nextPage" />
            <span class="visually-hidden">{{ t('web.journal.becomes') }}</span>
          </template>
          <UiColorMarker v-if="row.booking.stateTo !== undefined" :color="row.booking.stateTo.color"
            :label="row.booking.stateTo.name" wraps />
          <span v-else>{{ t('web.journal.withoutState') }}</span>
        </div>
      </template>
      <template #cell-amount="{ row, text }">
        <JournalStruck :struck="isReversed(row)">{{ text }}</JournalStruck>
        <div v-if="texts.entered(row) !== undefined" class="journal__muted journal__amounts">{{ texts.entered(row) }}</div>
        <div v-if="texts.stock(row) !== undefined" class="journal__muted journal__amounts">{{ texts.stock(row) }}</div>
      </template>
      <template #cell-user="{ row, text }">
        {{ text }}
        <div v-if="sourceBelowUser" class="journal__muted">{{ sourceOf(row) }}</div>
      </template>
      <template #cell-reference="{ row }"><JournalReference :line="row" :leads="leadsToJournal()" /></template>
      <template #summary><JournalSummary :sums="sums" :next-field="LIST_ID" /></template>
    </DataTable>
    <ReversalDialog v-if="reversing !== undefined" :key="reversing.lineKey" :access="access" :line="reversing"
      :reversed="done"
      @changed="stockChanged()" @close="close(reversing)" />
  </div>
</template>

<style scoped>
.journal {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

/*
 * W21.1, Q-UX-1: where the smallest widths of the columns do not fit, the table scrolls in any case: a name or a note wraps between its
 * words then, and only a word longer than the `max` of its column is broken. From 1280 px on they fit, and a word longer than what its
 * column gets is broken instead of pushing the user and the button of a reversal out of view.
 */
@media (max-width: 79.99rem) {
  .journal :deep(.data-table__content--limited) {
    overflow-wrap: break-word;
  }
}

.journal__line {
  white-space: nowrap;
}

/* What stands below a time or an amount may wrap, else it would widen a column whose first line stays whole. */
.journal__muted {
  white-space: normal;
  font-size: 0.875rem;
  font-weight: 400;
  color: var(--app-text-muted);
}

/* two amounts of the usual length beside each other */
.journal__amounts {
  min-width: 7rem;
}

.journal__type {
  display: inline-flex;
  align-items: center;
  gap: var(--app-space-1);
}

.journal__states {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-1);
}
</style>
