<script setup lang="ts">
import { computed } from 'vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import type { StockOverview } from './stockApi';
import { useValueKnown } from './valueKnown';

/**
 * W03.6, FM-S-5: the sums of everything the filters leave, on all pages, as the server gives them, and in words how far
 * the value is known (FM-PR-5): with what the entries without a price of their own are counted.
 */
const props = defineProps<{ totals: StockOverview['totals']; ofOneProduct?: boolean }>();
const { t } = useText();
const format = useFormat();

const valueKnown = useValueKnown();
const known = computed(() => valueKnown(props.totals));
</script>

<template>
  <dl class="stock-summary">
    <div v-if="!ofOneProduct">
      <dt>{{ t('web.stock.totals.products') }}</dt>
      <dd>{{ format.number(totals.products) }}</dd>
    </div>
    <div><dt>{{ t('web.stock.totals.entries') }}</dt><dd>{{ format.number(totals.entries) }}</dd></div>
    <div><dt>{{ t('web.stock.totals.value') }}</dt><dd>{{ format.price(totals.value) }}</dd></div>
  </dl>
  <p v-for="text in known" :key="text" class="stock-summary__hint">{{ text }}</p>
</template>

<style scoped>
.stock-summary {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1) var(--app-space-5);
  margin: 0;
}

.stock-summary > div {
  display: flex;
  gap: var(--app-space-2);
}

dt,
.stock-summary__hint {
  color: var(--app-text-muted);
}

dd {
  margin: 0;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.stock-summary__hint {
  margin: var(--app-space-1) 0 0;
  font-size: 0.875rem;
}
</style>
