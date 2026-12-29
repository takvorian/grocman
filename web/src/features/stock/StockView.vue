<script setup lang="ts">
import { computed, shallowRef } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, call } from '@/api';
import { useReachable } from '@/app/navigation/reachable';
import { BOOKING_KINDS } from '@/shared/booking';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import { PageNote, ReferenceFailure } from '@/shared/record';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import { useLabelPrinting } from './labelPrinting';
import StockAmountCell from './StockAmountCell.vue';
import { useStockActions } from './stockActions';
import type { StockOverview } from './stockApi';
import { entryTableFilters } from './entryTable/handedOver';
import { stockFilterParams, useStockFilters } from './stockFilters';
import {
  amountOf, Arranged, chillFromOf, dueDateOf, isChilled, linesOf, locationsOf, partsOf, statesOf, statusesOf, storesOf, valueOf,
  type StockLine,
} from './stockLines';
import StockMarkActions from './StockMarkActions.vue';
import StockProductCell from './StockProductCell.vue';
import StockStatusCell from './StockStatusCell.vue';
import StockSummary from './StockSummary.vue';
import { useStockTexts } from './stockTexts';

/**
 * W03, FM-S-5: what is in the house, a line per product with its entries below it or a line per entry. Everything the page
 * says about the stock (amounts, statuses, counters, sums) is the server's; the actions open their dialogs through
 * `@/shared/booking` and are there only when such a dialog exists.
 *
 * Other pages lead here with filters in the address, called by their keys (`stockFilters.ts`): `/stock?status=EXPIRED` (tiles of
 * the start page), `?locationType=COOLING` (leftovers), `?status=TO_CHILL&search=Milk` (a notification).
 */
const STOCK_ROUTE = 'stock';
const ENTRY_TABLE_ROUTE = 'stockEntryTable';
const LIST_ID = 'stock-list';
const LABELS_MESSAGE_ID = 'stock-labels-message';
const { t } = useText();
const texts = useStockTexts();
const messages = useStoredMessages();
/** What the server said beside the rows shown: the counters of the filter and the sums. */
const overview = shallowRef<Pick<StockOverview, 'statusCounts' | 'totals'>>();

const route = useRoute();
const router = useRouter();
const showOwnFilters = (): Promise<unknown> => keepingFocus(() => router.push({ name: STOCK_ROUTE }));

const reload = (): Promise<void> => stock.reload();
const actions = useStockActions(reload);
const labels = useLabelPrinting(LABELS_MESSAGE_ID, reload);
const { filters, choices } = useStockFilters(() => overview.value?.statusCounts);
const mayPurchase = computed(() => actions.offers('purchase'));
const reachable = useReachable();
/** W06.6: the same stock as a table to edit, narrowed by the filters both pages know. */
const editAsTable = (): Promise<unknown> => router.push({ name: ENTRY_TABLE_ROUTE, query: entryTableFilters(stock.filters) });
const canMark = computed(() => labels.permitted.value || actions.offers('merge'));

const columns = listColumns<StockLine>()([
  { key: 'product', label: textKey('web.stock.product'), value: ({ row }) => row.product.name, sortField: 'product',
    hideable: false, width: { min: 8, max: 18 } },
  { key: 'productGroup', label: textKey('web.stock.productGroup'), value: ({ row }) => row.productGroup?.name,
    sortField: 'productGroup', width: { min: 7, max: 12 }, hiddenByDefault: true },
  { key: 'amount', label: textKey('web.stock.amount'), value: (line) => texts.amount(amountOf(line)), sortField: 'amount',
    singleLine: true },
  { key: 'state', label: textKey('web.stock.state'), value: statesOf, width: { min: 7, max: 12 }, hiddenByDefault: true },
  { key: 'location', label: textKey('web.stock.location'), value: locationsOf, sortField: 'location',
    width: { min: 7, max: 12 } },
  { key: 'dueDate', label: textKey('web.stock.dueDate'), type: 'date', value: dueDateOf, sortField: 'dueDate' },
  { key: 'chillFrom', label: textKey('web.stock.chillFrom'), type: 'date', value: chillFromOf, sortField: 'chillFrom',
    wordInstead: ({ entry }) => (entry !== undefined && isChilled(entry) ? t('web.stock.chilled') : undefined) },
  { key: 'store', label: textKey('web.stock.store'), value: storesOf, width: { min: 7, max: 12 }, hiddenByDefault: true },
  { key: 'purchasedOn', label: textKey('web.stock.purchasedOnColumn'), type: 'date',
    value: ({ entry }) => entry?.entry.purchasedOn, hiddenByDefault: true },
  { key: 'status', label: textKey('web.stock.status'), width: { min: 8, max: 14 },
    value: (line) => statusesOf(line).map(texts.status).join(', ') },
  { key: 'value', label: textKey('web.stock.value'), type: 'price', value: valueOf, sortField: 'value' },
]);

const stock = useListView({
  viewKey: 'stock.overview',
  title: textKey('web.stock.title'),
  search: textKey('web.stock.search'),
  columns,
  compact: true,
  rowKey: (line) => line.key,
  rowName: texts.nameOf,
  subRows: partsOf,
  canMark: () => canMark.value,
  defaultSort: { field: 'product', direction: 'asc' },
  arrangements: { label: textKey('web.stock.arrangement'), options: [
    { value: Arranged.BY_PRODUCT, label: textKey('web.stock.byProduct'),
      count: textKey('web.stock.countProducts') },
    { value: Arranged.BY_ENTRY, label: textKey('web.stock.byEntry') },
  ] },
  rowButtons: (line) => actions.buttons(line),
  rowActions: (line) => actions.menu(line),
  showRowActions: () => actions.any.value,
  rowActionsDisabled: () => labels.busy.value,
  filters,
  preset: () => route.query,
  async load(query, signal) {
    const answer = await call(api.getStockOverview({
      query: { ...pageParams(query), ...stockFilterParams(query), grouped: query.arrangement !== Arranged.BY_ENTRY },
      signal, headers: listHeaders(query),
    }));
    if (!query.exporting && !signal.aborted) {
      overview.value = answer;
    }
    return { ...answer, content: linesOf(answer.content, query.arrangement) };
  },
});
</script>

<template>
  <UiPageHeader :title="t('web.stock.title')">
    <template v-if="mayPurchase || reachable(ENTRY_TABLE_ROUTE)" #actions>
      <UiButton v-if="reachable(ENTRY_TABLE_ROUTE)" variant="secondary" :label="t('web.stockEntries.open')" @click="editAsTable" />
      <UiButton v-if="mayPurchase" :icon="BOOKING_KINDS.purchase.icon" :label="t('web.stock.book')" @click="actions.purchase()" />
    </template>
  </UiPageHeader>
  <div class="stock">
    <PageNote v-if="stock.presetActive.value" class="stock__preset">
      <span>{{ t('web.stock.preset') }}</span>
      <UiButton variant="secondary" icon="resetFilters" :label="t('web.stock.presetEnd')" @click="showOwnFilters" />
    </PageNote>
    <div v-if="labels.failure.value !== undefined" :id="LABELS_MESSAGE_ID" tabindex="-1">
      <UiMessage :dismiss-label="t('web.list.dismiss')" @dismiss="labels.dismiss()">
        {{ messages.text(labels.failure.value.headline) }}
        <template v-if="labels.failure.value.reason !== undefined">
          {{ messages.text(labels.failure.value.reason, TRY_AGAIN) }}
        </template>
      </UiMessage>
    </div>
    <ReferenceFailure :list="choices.failure" :text="t('web.stock.filterFailed', [choices.failedLabels.value])" :next-field="LIST_ID" />
    <DataTable :id="LIST_ID" tabindex="-1" :list="stock">
      <template #marks="{ rows }">
        <StockMarkActions :marked="rows" :actions="actions" :labels="labels" />
      </template>
      <template #cell-product="{ row }">
        <StockProductCell :line="row" :leads-to-product="actions.leadsToProducts.value" />
      </template>
      <template #cell-amount="{ row }"><StockAmountCell :line="row" /></template>
      <template #cell-status="{ row }"><StockStatusCell :line="row" /></template>
      <template #summary><StockSummary v-if="overview !== undefined" :totals="overview.totals" /></template>
    </DataTable>
  </div>
</template>

<style scoped>
.stock {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.stock__preset {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-4);
}
</style>
