<script setup lang="ts">
import { computed, shallowRef } from 'vue';
import { api, call } from '@/api';
import type { BookingProduct } from '@/shared/booking';
import type { PageAccess } from '@/shared/composables/pageAccess';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { DataTable, listColumns, listHeaders, pageParams, useListView, type PresetSource } from '@/shared/list';
import { ReferenceFailure } from '@/shared/record';
import { UiMessage } from '@/shared/ui';
import { useLabelPrinting } from './labelPrinting';
import StockAmountCell from './StockAmountCell.vue';
import { useStockActions, type StockActions } from './stockActions';
import type { StockOverview } from './stockApi';
import { stockFilterParams, useStockFilters } from './stockFilters';
import {
  amountOf, Arranged, chillFromOf, dueDateOf, isChilled, linesOf, locationsOf, partsOf, statesOf, statusesOf, storesOf,
  valueOf,
  type StockLine,
} from './stockLines';
import StockMarkActions from './StockMarkActions.vue';
import StockProductCell from './StockProductCell.vue';
import StockStatusCell from './StockStatusCell.vue';
import StockSummary from './StockSummary.vue';
import { useStockTexts } from './stockTexts';

/**
 * W03, FM-S-5: what is in the house, a line per product with its entries below it or a line per entry. Everything the
 * page says about the stock (amounts, statuses, counters, sums) is the server's; the actions open their dialogs through
 * `@/shared/booking` and are there only when such a dialog exists. W04.6: with `product` the entries of this product
 * alone, a line per entry as they stand below their product on the page; its filters are not remembered.
 */
const props = defineProps<{ access: PageAccess; preset?: PresetSource; product?: BookingProduct }>();
const emit = defineEmits<{
  /** How many open entries the list knows of: only an answer without filters tells it. */
  counted: [entries: number, isFiltered: boolean];
}>();
defineSlots<{
  /**
   * What stands above the list; `presetActive`: the list shows the filters of the address. `filters`, `search`: what
   * the list is narrowed by now, wherever that comes from, for a page that hands it on.
   */
  head?(scope: {
    actions: StockActions;
    presetActive: boolean;
    filters: typeof stock.filters;
    search: string;
  }): unknown;
}>();
const LIST_ID = 'stock-list';
const LABELS_MESSAGE_ID = 'stock-labels-message';
const { t } = useText();
const texts = useStockTexts();
const messages = useStoredMessages();
/** What the server said beside the rows shown: the counters of the filter and the sums. */
const overview = shallowRef<Pick<StockOverview, 'statusCounts' | 'totals'>>();

const reload = (): Promise<void> => stock.reload();
const actions = useStockActions(props.access, reload);
const labels = useLabelPrinting(props.access, LABELS_MESSAGE_ID, reload);
const { filters, choices } = useStockFilters(() => overview.value?.statusCounts, props.product !== undefined);
const canMark = computed(() => labels.permitted.value || actions.offers('merge'));

const allColumns = listColumns<StockLine>()([
  { key: 'product', label: textKey('web.stock.product'), value: ({ row }) => row.product.name, sortField: 'product',
    hideable: false, width: { min: 8, max: 18 } },
  { key: 'productGroup', label: textKey('web.stock.productGroup'), value: ({ row }) => row.productGroup?.name,
    sortField: 'productGroup', width: { min: 7, max: 12 }, hiddenByDefault: true },
  { key: 'amount', label: textKey('web.stock.amount'), value: (line) => texts.amount(amountOf(line)),
    sortField: 'amount',
    singleLine: true },
  { key: 'state', label: textKey('web.stock.state'), value: statesOf, width: { min: 7, max: 12 },
    hiddenByDefault: true },
  { key: 'location', label: textKey('web.stock.location'), value: locationsOf, sortField: 'location',
    width: { min: 7, max: 12 } },
  { key: 'dueDate', label: textKey('web.stock.dueDate'), type: 'date', value: dueDateOf, sortField: 'dueDate' },
  { key: 'chillFrom', label: textKey('web.stock.chillFrom'), type: 'date', value: chillFromOf, sortField: 'chillFrom',
    wordInstead: ({ entry }) => (entry !== undefined && isChilled(entry) ? t('web.stock.chilled') : undefined) },
  { key: 'store', label: textKey('web.stock.store'), value: storesOf, width: { min: 7, max: 12 },
    hiddenByDefault: true },
  { key: 'purchasedOn', label: textKey('web.stock.purchasedOnColumn'), type: 'date',
    value: ({ entry }) => entry?.entry.purchasedOn, hiddenByDefault: true },
  { key: 'status', label: textKey('web.stock.status'), width: { min: 8, max: 14 },
    value: (line) => statusesOf(line).map(texts.status).join(', ') },
  { key: 'value', label: textKey('web.stock.value'), type: 'price', value: valueOf, sortField: 'value' },
]);
/** Of one product: neither its name nor its group tells the lines apart. */
const entryColumns = allColumns.filter(({ key }) => key !== 'productGroup').map((column) => (column.key === 'product'
  ? { key: column.key, label: textKey('web.stock.entry'), value: texts.purchaseOf, hideable: false,
    width: { min: 8, max: 18 } }
  : column));

const stock = useListView({
  viewKey: props.product === undefined ? 'stock.overview' : 'products.stock',
  title: textKey('web.stock.title'),
  ...(props.product === undefined ? { search: textKey('web.stock.search') } : {}),
  columns: props.product === undefined ? allColumns : entryColumns,
  compact: true,
  rowKey: (line) => line.key,
  rowName: texts.nameOf,
  subRows: partsOf,
  canMark: () => canMark.value,
  defaultSort: props.product === undefined ? { field: 'product', direction: 'asc' }
    : { field: 'dueDate', direction: 'asc' },
  ...(props.product === undefined ? { arrangements: { label: textKey('web.stock.arrangement'), options: [
    { value: Arranged.BY_PRODUCT, label: textKey('web.stock.byProduct'),
      count: textKey('web.stock.countProducts') },
    { value: Arranged.BY_ENTRY, label: textKey('web.stock.byEntry') },
  ] } } : {}),
  rowButtons: (line) => actions.buttons(line),
  rowActions: (line) => actions.menu(line),
  showRowActions: () => actions.any.value,
  rowActionsDisabled: () => labels.busy.value,
  filters,
  rememberFilters: props.product === undefined,
  preset: () => props.preset ?? {},
  async load(query, signal) {
    const narrowed = stockFilterParams(query);
    const answer = await call(api.getStockOverview({
      query: { ...pageParams(query), ...narrowed, productId: props.product?.id,
        grouped: props.product === undefined && query.arrangement !== Arranged.BY_ENTRY },
      signal, headers: listHeaders(query),
    }));
    if (!query.exporting && !signal.aborted) {
      overview.value = answer;
      emit('counted', answer.totals.entries, Object.values(narrowed).some((value) => value !== undefined));
    }
    return { ...answer, content: props.product === undefined ? linesOf(answer.content, query.arrangement)
      : answer.content.flatMap((row) => partsOf({ key: '', row, isPart: false })) };
  },
});
</script>

<template>
  <slot name="head" :actions="actions" :preset-active="stock.presetActive.value" :filters="stock.filters"
    :search="stock.search.value" />
  <div class="stock">
    <div v-if="labels.failure.value !== undefined" :id="LABELS_MESSAGE_ID" tabindex="-1">
      <UiMessage :dismiss-label="t('web.list.dismiss')" @dismiss="labels.dismiss()">
        {{ messages.text(labels.failure.value.headline) }}
        <template v-if="labels.failure.value.reason !== undefined">
          {{ messages.text(labels.failure.value.reason, TRY_AGAIN) }}
        </template>
      </UiMessage>
    </div>
    <ReferenceFailure :list="choices.failure" :text="t('web.stock.filterFailed', [choices.failedLabels.value])"
      :next-field="LIST_ID" />
    <DataTable :id="LIST_ID" tabindex="-1" :list="stock">
      <template #marks="{ rows }">
        <StockMarkActions :marked="rows" :actions="actions" :labels="labels" />
      </template>
      <template #cell-product="{ row }">
        <StockProductCell :line="row" :leads-to-product="actions.leadsToProducts.value" />
      </template>
      <template #cell-amount="{ row }"><StockAmountCell :line="row" /></template>
      <template #cell-status="{ row }"><StockStatusCell :line="row" /></template>
      <template #summary><StockSummary v-if="overview !== undefined" :totals="overview.totals"
        :of-one-product="product !== undefined" /></template>
    </DataTable>
  </div>
</template>

<style scoped>
.stock {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
