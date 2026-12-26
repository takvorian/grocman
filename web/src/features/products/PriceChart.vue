<script setup lang="ts">
import { computed } from 'vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiChartMarker, UiTimeChart, type ChartPeriod, type ChartPoint, type ChartSeries } from '@/shared/ui';
import { AMOUNT, PRICE } from './limits';
import type { PriceStore } from './priceHistory';
import type { PriceHistory, PriceHistoryEntry } from './pricesApi';
import { markerKind, styleIndexOf } from './priceStyle';

/**
 * W04.9, FM-PR-6: a line per store in its colour, one for the prices without a store. Special offers have a ring
 * around their marker; an excluded price (FM-PR-4) is a cross on no line. Prices that do not convert are not here: the page says so.
 */
const props = defineProps<{ history: PriceHistory; stores: readonly PriceStore[]; period: ChartPeriod; productName: string;
  /** The table shows only a part of these prices. */
  isTableFiltered: boolean }>();
const { t } = useText();
const format = useFormat();

type PricedEntry = PriceHistoryEntry & { price: number };
const priced = computed(() => props.history.entries.filter((entry): entry is PricedEntry => entry.price !== undefined));

function describe({ entry, price }: PricedEntry): string[] {
  return [
    t('web.products.prices.perUnit', [format.price(price), props.history.unit.name]),
    format.date(entry.date), entry.store?.name ?? t('web.products.prices.noStore'),
    t('web.products.prices.packageFor', [format.price(entry.packPrice),
      format.amount(entry.packAmount, entry.packUnit.abbreviation, AMOUNT.fractionDigits)]),
    ...(entry.discounted ? [t('web.products.prices.discounted')] : []),
    ...(entry.excluded ? [t('web.products.prices.excludedMark')] : []),
  ];
}

function pointOf(entry: PricedEntry): ChartPoint {
  const { id, date } = entry.entry;
  return { id, date, value: entry.price, kind: markerKind(entry.entry), description: describe(entry) };
}

const series = computed<ChartSeries[]>(() => [...props.stores, undefined].map((store) => ({
  key: String(store?.id ?? ''), label: store?.name ?? t('web.products.prices.noStore'), color: store?.color,
  styleIndex: styleIndexOf(props.stores, store?.id),
  points: priced.value.filter(({ entry }) => entry.store?.id === store?.id).map(pointOf),
})).filter(({ points }) => points.length > 0));

const DISCOUNTED = markerKind({ excluded: false, discounted: true });
const EXCLUDED = markerKind({ excluded: true, discounted: false });
const isExcluded = computed(() => priced.value.some(({ entry }) => entry.excluded));
const isDiscounted = computed(() => priced.value.some(({ entry }) => entry.discounted && !entry.excluded));
</script>

<template>
  <UiTimeChart :label="t('web.products.prices.chart.label', [productName, history.unit.name])"
    :description="isTableFiltered ? t('web.products.prices.chart.descriptionFiltered')
      : t('web.products.prices.chart.description')"
    :legend-label="t('web.products.prices.chart.legend')" :series="series" :period="period"
    :value-decimals="PRICE.fractionDigits" :format-value="format.price" :format-date="format.date">
    <template #legend>
      <li v-if="isDiscounted"><UiChartMarker :kind="DISCOUNTED" /> {{ t('web.products.prices.chart.discounted') }}</li>
      <li v-if="isExcluded"><UiChartMarker :kind="EXCLUDED" /> {{ t('web.products.prices.chart.excluded') }}</li>
    </template>
  </UiTimeChart>
</template>
