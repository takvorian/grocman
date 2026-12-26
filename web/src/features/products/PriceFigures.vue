<script setup lang="ts">
import { computed, useId } from 'vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import type { PriceHistory } from './pricesApi';

/** W04.9, FM-PR-6: the key figures of a price history as the server calculated them, never from the rounded prices. */
const props = defineProps<{ history: PriceHistory }>();
const { t } = useText();
const format = useFormat();
const headingId = useId();

const PERCENT_DIGITS = 2;
const signed = (value: number, text: string): string => (value > 0 ? t('web.products.prices.figures.more', [text]) : text);

/** D44 (c): both are rounded for themselves, so a change of 0.00 can stand beside a percentage that is not 0. */
const change = computed(() => {
  const statistics = props.history.statistics;
  if (statistics === undefined) {
    return '';
  }
  const absolute = signed(statistics.change, format.price(statistics.change));
  const percent = statistics.changePercent;
  return percent === undefined ? absolute : t('web.products.prices.figures.changeBoth', [absolute,
    signed(percent, t('web.products.prices.figures.percent', [format.number(percent, PERCENT_DIGITS)]))]);
});
const figures = computed(() => {
  const statistics = props.history.statistics;
  return statistics === undefined ? [] : [
    { name: t('web.products.prices.figures.last'), value: format.price(statistics.last) },
    { name: t('web.products.prices.figures.lowest'), value: format.price(statistics.lowest) },
    { name: t('web.products.prices.figures.highest'), value: format.price(statistics.highest) },
    { name: t('web.products.prices.figures.mean'), value: format.price(statistics.mean) },
    { name: t('web.products.prices.figures.change'), value: change.value },
    { name: t('web.products.prices.figures.count'), value: t('web.products.prices.figures.countOf',
      [format.number(statistics.count), format.number(props.history.entries.length)]) },
  ];
});
</script>

<template>
  <section class="price-figures" :aria-labelledby="headingId">
    <h3 :id="headingId" class="price-figures__heading">{{ t('web.products.prices.figures.title', [history.unit.name]) }}</h3>
    <p v-if="figures.length === 0" class="price-figures__none">{{ t('web.products.prices.figures.none') }}</p>
    <dl v-else class="price-figures__list">
      <div v-for="{ name, value } in figures" :key="name" class="price-figures__figure">
        <dt>{{ name }}</dt>
        <dd>{{ value }}</dd>
      </div>
    </dl>
  </section>
</template>

<style scoped>
.price-figures {
  min-width: 0;
}

.price-figures__heading {
  margin: 0 0 var(--app-space-2);
  overflow-wrap: anywhere;
  font-size: 1rem;
}

.price-figures__none {
  margin: 0;
  color: var(--app-text-muted);
}

.price-figures__list {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 10rem), 1fr));
  gap: var(--app-space-3);
  margin: 0;
}

.price-figures__figure dt {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.price-figures__figure dd {
  margin: 0;
  font-weight: 600;
  overflow-wrap: anywhere;
}
</style>
