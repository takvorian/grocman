<script setup lang="ts">
import { computed, nextTick, onMounted, ref, useId, useTemplateRef, watch } from 'vue';
import { isApiError } from '@/api';
import { useReachable } from '@/app/navigation/reachable';
import { useStockRevision } from '@/shared/booking';
import { journalOf } from '@/shared/booking/reversal';
import { keepingFocus } from '@/shared/composables/focusReturn';
import type { ReadingOptions } from '@/shared/composables/useReading';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText, type TextKey } from '@/shared/i18n';
import { PRICE_SOURCES } from '@/shared/i18n/dynamicKeys';
import {
  booleanFilter, choiceFilter, containsText, DataTable, listColumns, pageLocally, useListView,
} from '@/shared/list';
import {
  PageNote, RecordMessage, ReferenceFailure, SectionHead, useRecordChanges, useRecordEditing, useReferenceList,
} from '@/shared/record';
import {
  UiButton, UiChartMarker, UiDateField, UiLiveRegion, UiMessage, UiSegmented, UiSelectField, useAnnouncer,
  type MenuEntry,
} from '@/shared/ui';
import { loadAllUnits } from '@/shared/units';
import { guardTabDialog } from './dialogGuard';
import { AMOUNT } from './limits';
import PriceChart from './PriceChart.vue';
import PriceDialog from './PriceDialog.vue';
import PriceFigures from './PriceFigures.vue';
import { usePriceHistory } from './priceHistory';
import { isPricePeriod } from './pricePeriod';
import { deletePrice, DISH_HAS_NO_PRICES, setPriceExcluded, type Price, type PriceHistoryEntry } from './pricesApi';
import { arePricesTooSmall, MEASURES } from './priceUnit';
import { markerKind, styleIndexOf } from './priceStyle';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';

/**
 * W04.9, FM-PR: the prices of a food: chart and key figures for the chosen period, unit and store, and the entries as a
 * table, which is the text version of the chart. Whoever may change master data records prices, corrects and deletes those
 * entered by hand and excludes any as an outlier.
 */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { t, locale } = useText();
const format = useFormat();
const messages = useStoredMessages();
const announcer = useAnnouncer();
const id = useId();
const headingId = `${id}-heading`;
const unitFieldId = `${id}-unit`;

const units = useReferenceList(loadAllUnits);
const prices = usePriceHistory(() => props.product, units);
const { history } = prices;

/** In rem: long names and notes wrap (Q-UX-1). */
const TEXT_WIDTH = { min: 5, max: 14 };
const STORE_WIDTH = { min: 8.5, max: 14 };
const NOTE_WIDTH = { min: 7, max: 18 };
type Source = Price['source'];

const unitName = computed(() => history.value?.unit.name ?? props.product.stockUnit.name);
const packageOf = ({ packAmount, packUnit }: Price): string => format.amount(packAmount, packUnit.abbreviation,
  AMOUNT.fractionDigits);
const recordedPrice = ({ pricePerUnit, unit }: Price): string => t('web.products.prices.perUnit',
  [format.price(pricePerUnit), unit.name]);
const storeName = ({ store }: Price): string => store?.name ?? t('web.products.prices.noStore');

/** Where an entry comes from is a column of its own, with the way to its booking (FM-PR-2). */
const columns = computed(() => listColumns<PriceHistoryEntry>()([
  { key: 'date', label: textKey('web.products.prices.date'), type: 'date', value: ({ entry }) => entry.date,
    sortField: 'date', hideable: false },
  { key: 'store', label: textKey('web.products.prices.store'), value: ({ entry }) => storeName(entry), sortField: 'store',
    width: STORE_WIDTH },
  { key: 'package', label: textKey('web.products.prices.package'), value: ({ entry }) => packageOf(entry), singleLine: true },
  { key: 'packPrice', label: textKey('web.products.prices.packPrice'), type: 'price', value: ({ entry }) => entry.packPrice,
    sortField: 'packPrice' },
  { key: 'price', label: textKey('web.products.prices.priceIn'), labelArgs: [unitName.value], type: 'price',
    value: ({ price }) => price, sortField: 'price' },
  { key: 'recorded', label: textKey('web.products.prices.recorded'), value: ({ entry }) => recordedPrice(entry),
    hiddenByDefault: true, singleLine: true },
  { key: 'content', label: textKey('web.products.prices.content'), hiddenByDefault: true, singleLine: true,
    value: ({ entry }) => format.amount(entry.stockAmount, entry.unit.abbreviation, AMOUNT.fractionDigits) },
  { key: 'barcode', label: textKey('web.products.prices.barcode'), value: ({ entry }) => entry.barcode?.barcode,
    sortField: 'barcode', width: TEXT_WIDTH },
  { key: 'source', label: textKey('web.products.prices.source'), sortField: 'source', width: TEXT_WIDTH,
    value: ({ entry }) => t(enumKey('PriceSource', entry.source)) },
  { key: 'discounted', label: textKey('web.products.prices.discounted'), type: 'boolean',
    value: ({ entry }) => entry.discounted, sortField: 'discounted' },
  { key: 'excluded', label: textKey('web.products.prices.excluded'), type: 'boolean', value: ({ entry }) => entry.excluded,
    sortField: 'excluded' },
  { key: 'note', label: textKey('web.products.prices.note'), value: ({ entry }) => entry.note, width: NOTE_WIDTH },
]));

/** FM-PR-3, D44 (h): every source there is, also those of which this product has no price yet. */
const sourceOptions = () => PRICE_SOURCES.map((source: Source) => ({ value: source,
  label: t(enumKey('PriceSource', source)) }));
const isReachable = useReachable();
/** FM-PR-2: the booking of a purchase in the journal, for who may read it. */
function bookingOf({ stockTransactionId }: Price): ReturnType<typeof journalOf> | undefined {
  const target = stockTransactionId === undefined ? undefined : journalOf(stockTransactionId);
  return target !== undefined && isReachable(target.name) ? target : undefined;
}
const rowName = ({ entry }: PriceHistoryEntry): string => t('web.products.prices.entryName',
  [format.date(entry.date), storeName(entry), format.price(entry.packPrice)]);

interface TableFilters {
  source: string;
  discounted: boolean | null;
  excluded: boolean | null;
}
const isFound = ({ entry }: PriceHistoryEntry, search: string): boolean =>
  [storeName(entry), entry.barcode?.barcode ?? '', entry.note ?? ''].some((text) => containsText(text, search));
const passes = ({ entry }: PriceHistoryEntry, { source, discounted, excluded }: TableFilters): boolean =>
  (source === '' || entry.source === source) && (discounted === null || entry.discounted === discounted)
    && (excluded === null || entry.excluded === excluded);

/** The table is the text of the chart, so each product opens with the whole of it: its filters are not remembered. */
const list = useListView({
  viewKey: 'products.prices',
  rememberFilters: false,
  title: textKey('web.products.prices.entries'),
  columns,
  rowKey: ({ entry }) => entry.id,
  rowName,
  compact: true,
  defaultSort: { field: 'date', direction: 'desc' },
  search: textKey('web.products.prices.search'),
  filters: {
    source: choiceFilter(textKey('web.products.prices.source'), sourceOptions),
    discounted: booleanFilter(textKey('web.products.prices.discounted'), { yes: textKey('web.list.yes'), no: textKey('web.list.no') }),
    excluded: booleanFilter(textKey('web.products.prices.excluded'), { yes: textKey('web.list.yes'), no: textKey('web.list.no') }),
  },
  rowActions: actions,
  showRowActions: () => props.page.canWrite,
  rowActionsDisabled: () => changes.busy.value,
  /** The latest first, also among those of one day. */
  load: async (query) => pageLocally([...await prices.entries()].reverse(), query, {
    columns: columns.value,
    matches: isFound,
    passes,
  }, locale.value),
});

/** Chart, figures and table together; the table is done last. */
function read(options?: ReadingOptions): Promise<void> {
  void prices.load(options);
  return list.reload();
}
const refresh = (): Promise<void> => read();
/**
 * FM-BK-3, FM-PR-2: a purchase made or undone, wherever that was, records or withdraws prices. Nobody waits for that
 * reading: when it fails, what is shown stays, and the page says that it may be out of date.
 */
watch([() => props.product.version, useStockRevision()], ([version], [before]) =>
  void read({ background: version === before }));

const changes = useRecordChanges({ refresh });
const editing = useRecordEditing<{ price?: Price }>(refresh);
guardTabDialog(useTemplateRef<{ confirmDiscard(): Promise<boolean> }>('dialog'));

/** Why a price that was saved is not to be seen, while that is so. */
const notShown = ref<TextKey>();
function reasonNotShown(id: number): TextKey | undefined {
  if (history.value === undefined) {
    return textKey('web.products.prices.saved.nothingShown');
  }
  const row = history.value.entries.find(({ entry }) => entry.id === id);
  if (row === undefined) {
    return textKey('web.products.prices.saved.elsewhere');
  }
  return isFound(row, list.search.value.trim()) && passes(row, list.filters) ? undefined
    : textKey('web.products.prices.saved.filtered');
}
watch(() => [list.search.value, { ...list.filters }], () => {
  notShown.value = undefined;
});
function edit(entry: { price?: Price }): void {
  notShown.value = undefined;
  editing.open(entry);
}
/** The dialog gives the focus back to the menu of the row, and the row can be gone once the prices are read (Q-UX-1). */
async function closed(reading: Promise<unknown>): Promise<void> {
  await nextTick();
  await keepingFocus(() => reading);
}
async function saved(price: Price): Promise<void> {
  await closed(editing.saved());
  notShown.value = reasonNotShown(price.id);
}

/** FM-PR-8: the page reads a product again that someone else made a dish, and the tab says that it has no prices. */
async function noticingDish<T>(request: () => Promise<T>): Promise<T> {
  try {
    return await request();
  } catch (error) {
    if (isApiError(error, DISH_HAS_NO_PRICES)) {
      props.page.productChanged();
    }
    throw error;
  }
}

function exclude(price: Price, excluded: boolean): Promise<void> {
  return changes.run(async () => {
    await noticingDish(() => setPriceExcluded(props.product.id, price, excluded));
    await refresh();
    announcer.announce(excluded ? t('web.products.prices.nowExcluded') : t('web.products.prices.nowIncluded'));
  });
}

/** FM-PR-3, FM-PR-4: only what was entered by hand is changed or deleted, everything can be excluded. */
function actions(row: PriceHistoryEntry): MenuEntry[] {
  const { entry } = row;
  const exclusion: MenuEntry = { kind: 'action', id: 'exclude', icon: entry.excluded ? 'undo' : 'close',
    label: entry.excluded ? t('web.products.prices.include') : t('web.products.prices.exclude'),
    select: () => void exclude(entry, !entry.excluded) };
  return entry.source !== 'MANUAL' ? [exclusion] : [
    { kind: 'action', id: 'edit', label: t('web.products.prices.edit'), icon: 'edit', select: () => edit({ price: entry }) },
    exclusion,
    { kind: 'action', id: 'delete', label: t('web.products.prices.delete'), icon: 'delete',
      select: () => void changes.remove({ name: rowName(row), version: entry.version,
        send: (headers) => noticingDish(() => deletePrice(props.product.id, entry.id, headers)), done: refresh, refresh }) },
  ];
}

/** Another period, unit or store: the table starts at its first page. */
function choose(change: () => void): Promise<void> {
  notShown.value = undefined;
  change();
  return list.reload({ toFirstPage: true });
}

const periods = computed(() => [
  { value: 'SIX_MONTHS', label: t('web.products.prices.period.sixMonths') },
  { value: 'ONE_YEAR', label: t('web.products.prices.period.oneYear') },
  { value: 'ALL', label: t('web.products.prices.period.all') },
  { value: 'CUSTOM', label: t('web.products.prices.period.custom') },
]);
const ALL = 'ALL';
function choosePeriod(period: string): void {
  if (isPricePeriod(period)) {
    void choose(() => prices.choosePeriod(period));
  }
}
const fieldErrors = computed(() => ({ from: messages.fieldMessages(prices.fieldMessages.value.from, TRY_AGAIN),
  to: messages.fieldMessages(prices.fieldMessages.value.to, TRY_AGAIN),
  unit: messages.fieldMessages(prices.fieldMessages.value.unit, TRY_AGAIN) }));

/**
 * The stock unit, the purchase unit and the measures, in which packages of every size compare. Which of them the product
 * converts into only the server knows (D44 (d)); it says so when one is chosen.
 */
const unitOptions = computed(() => {
  const { stockUnit, purchaseUnit } = props.product;
  const own = [{ value: '', label: t('web.products.prices.stockUnit', [stockUnit.name]) },
    ...(purchaseUnit === undefined || purchaseUnit.id === stockUnit.id ? [] : [{ value: String(purchaseUnit.id),
      label: t('web.products.prices.purchaseUnit', [purchaseUnit.name]) }])];
  return [...own, ...(units.records.value ?? []).filter(({ id: unit, active, kind }) => active && MEASURES.includes(kind)
    && unit !== stockUnit.id && unit !== purchaseUnit?.id).map((unit) => ({ value: String(unit.id), label: unit.name }))];
});
watch(unitOptions, (options) => { // the purchase unit was changed
  if (units.records.value !== undefined && !options.some(({ value }) => value === prices.unitId.value)) {
    void choose(() => prices.chooseUnit(''));
  }
});
const storeOptions = computed(() => prices.stores.value.map((store) => ({ value: String(store.id), label: store.name })));

const isPerPackage = computed(() => units.records.value?.find((unit) => unit.id === history.value?.unit.id)?.kind === 'PACKAGE');
/** Names only ways the choice "prices per" has. */
const tooSmallNote = computed(() => {
  const { stockUnit, purchaseUnit } = props.product;
  const isPurchaseUnitOffered = purchaseUnit !== undefined && ![stockUnit.id, history.value?.unit.id].includes(purchaseUnit.id);
  const larger = prices.largerUnits.value.find((unit) => unit.id !== purchaseUnit?.id);
  const [first, second] = [...(isPurchaseUnitOffered ? [purchaseUnit.name] : []), ...(larger === undefined ? [] : [larger.name])];
  if (first === undefined) {
    return t('web.products.prices.tooSmall.only');
  }
  return second === undefined ? t('web.products.prices.tooSmall.oneWay', [first])
    : t('web.products.prices.tooSmall.twoWays', [first, second]);
});
const nothingFound = computed(() => (prices.storeId.value !== '' ? t('web.products.prices.none.store')
  : prices.period.value === 'ALL' ? t('web.products.prices.none.ever') : t('web.products.prices.none.period')));
const inChart = computed(() => history.value?.entries.filter(({ price }) => price !== undefined).length ?? 0);
/** D44 (d): without a way into the unit, or with a price too large or too small to be shown. */
const apart = computed(() => (history.value?.entries.length ?? 0) - inChart.value);

const head = useTemplateRef<{ heading: HTMLElement | null }>('head');
onMounted(() => props.page.arrived(head.value?.heading ?? null));
</script>

<template>
  <section class="price-history" :aria-labelledby="headingId">
    <SectionHead :id="headingId" ref="head" :title="t('web.products.tab.prices')">
      <UiButton v-if="page.canWrite" variant="secondary" icon="add" :label="t('web.products.prices.add')" @click="edit({})" />
    </SectionHead>
    <UiMessage v-if="editing.gone.value" :dismiss-label="t('web.list.dismiss')" @dismiss="editing.dismiss()">
      {{ t('web.products.prices.gone') }}
    </UiMessage>
    <UiMessage v-if="notShown !== undefined" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
      @dismiss="notShown = undefined">
      {{ t(notShown) }}
    </UiMessage>
    <RecordMessage :changes="changes" />
    <UiLiveRegion :announcer="announcer" />

    <div class="price-history__choices">
      <div class="price-history__period">
        <span class="price-history__label" aria-hidden="true">{{ t('web.products.prices.period.label') }}</span>
        <UiSegmented :model-value="prices.period.value ?? ''" :options="periods"
          :label="t('web.products.prices.period.label')" @update:model-value="choosePeriod" />
      </div>
      <template v-if="prices.period.value === 'CUSTOM'">
        <UiDateField :id="`${id}-from`" :model-value="prices.range.value.from" :label="t('web.products.prices.period.from')"
          :errors="fieldErrors.from"
          @update:model-value="choose(() => prices.enterRange({ ...prices.range.value, from: $event }))" />
        <UiDateField :id="`${id}-to`" :model-value="prices.range.value.to" :label="t('web.products.prices.period.to')"
          :errors="fieldErrors.to"
          @update:model-value="choose(() => prices.enterRange({ ...prices.range.value, to: $event }))" />
      </template>
      <UiSelectField :id="unitFieldId" :model-value="prices.unitId.value"
        :label="t('web.products.prices.per')" :options="unitOptions" :errors="fieldErrors.unit"
        @update:model-value="choose(() => prices.chooseUnit($event))" />
      <UiSelectField v-if="storeOptions.length > 0" :id="`${id}-store`" :model-value="prices.storeId.value"
        :label="t('web.products.prices.store')" :options="storeOptions" :placeholder="t('web.products.prices.allStores')"
        @update:model-value="choose(() => prices.chooseStore($event))" />
    </div>
    <ReferenceFailure :list="units" :text="t('web.products.prices.unitsFailed')" :next-field="unitFieldId" />

    <UiMessage v-if="prices.outdated.value" tone="info" politeness="polite">
      <span class="price-history__failure">
        <span>{{ t('web.products.prices.outdated') }}</span>
        <UiButton variant="secondary" icon="reload" :label="t('web.record.failed.retry')" @click="keepingFocus(refresh)" />
      </span>
    </UiMessage>
    <UiMessage v-if="prices.failure.value !== undefined">
      <span class="price-history__failure">
        <span>{{ messages.text(prices.failure.value, TRY_AGAIN) }}</span>
        <UiButton variant="secondary" icon="reload" :label="t('web.record.failed.retry')" @click="keepingFocus(refresh)" />
      </span>
    </UiMessage>
    <p v-else-if="history === undefined && prices.loading.value" class="price-history__loading">
      {{ t('web.products.prices.loading') }}
    </p>
    <template v-else-if="history !== undefined">
      <div class="price-history__overview" role="group" :aria-labelledby="headingId" tabindex="-1" data-focus-home
        :aria-busy="prices.loading.value">
        <div v-if="history.entries.length === 0" class="price-history__none">
          <PageNote placeholder>
            {{ nothingFound }} <template v-if="page.canWrite">{{ t('web.products.prices.none.writer') }}</template>
          </PageNote>
          <UiButton v-if="prices.period.value !== 'ALL'" variant="secondary" :label="t('web.products.prices.none.showAll')"
            @click="keepingFocus(() => choose(() => prices.choosePeriod(ALL)))" />
        </div>
        <template v-else>
          <div class="price-history__chart">
            <PriceChart v-if="inChart > 0" :history="history" :stores="prices.stores.value" :period="prices.shownPeriod.value"
              :product-name="product.name" :is-table-filtered="list.narrowed.value" />
            <UiButton v-if="inChart > 0 && list.narrowed.value" class="price-history__reset" variant="secondary"
              icon="resetFilters" :label="t('web.products.prices.chart.wholeTable')"
              @click="keepingFocus(() => list.resetFilters())" />
            <PageNote v-if="apart > 0">
              {{ t('web.products.prices.apart', [history.unit.name, format.number(apart)]) }}
            </PageNote>
            <PageNote v-if="history.statistics?.count === 1">{{ t('web.products.prices.single') }}</PageNote>
          </div>
          <div class="price-history__figures">
            <PriceFigures :history="history" />
            <PageNote v-if="arePricesTooSmall(history)">{{ tooSmallNote }}</PageNote>
          </div>
        </template>
      </div>
      <PageNote v-if="isPerPackage">{{ t('web.products.prices.perPackage', [history.unit.name]) }}</PageNote>
    </template>

    <DataTable v-if="history !== undefined" :list="list">
      <template #cell-store="{ row, text }">
        <UiChartMarker :style-index="styleIndexOf(prices.stores.value, row.entry.store?.id)" :color="row.entry.store?.color"
          :kind="markerKind(row.entry)" /> {{ text }}
      </template>
      <template #cell-source="{ row, text }">
        <RouterLink v-if="bookingOf(row.entry)" :to="bookingOf(row.entry) ?? ''"
          :aria-label="t('web.products.prices.booking', [text, rowName(row)])">
          {{ text }}
        </RouterLink>
        <template v-else>{{ text }}</template>
      </template>
      <template #cell-price="{ row, text }">
        <template v-if="row.price !== undefined">{{ text }}</template>
        <span v-else class="price-history__apart">{{ t('web.products.prices.onlyRecorded', [recordedPrice(row.entry)]) }}</span>
      </template>
    </DataTable>

    <PriceDialog v-if="editing.entry.value !== undefined" :key="editing.opening.value" ref="dialog" :product="product"
      :price="editing.entry.value.price" @close="editing.close()" @saved="saved" @changed="refresh()"
      @gone="closed(editing.deleted())" @dish="page.productChanged()" />
  </section>
</template>

<style scoped>
.price-history {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}

.price-history__choices {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-3);
  align-items: flex-start;
}

/* Long names and messages do not push the other choices away. */
.price-history__choices > * {
  max-width: min(100%, 20rem);
}

.price-history__period {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.price-history__failure {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}

.price-history__loading {
  margin: 0;
}

.price-history__overview {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-5);
  align-items: flex-start;
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

/* As the rows of a table (DataTable). */
.price-history__overview[aria-busy='true'] > * {
  opacity: 0.6;
}

/* The figures stand beside the chart where both have room, else below it. */
.price-history__overview > * {
  flex: 1 1 14rem;
}

.price-history__overview > .price-history__chart {
  display: flex;
  flex: 4 1 34rem;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

.price-history__none,
.price-history__figures {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

.price-history__none {
  align-items: center;
}

.price-history__reset {
  align-self: flex-start;
}

.price-history__apart {
  color: var(--app-text-muted);
}
</style>
