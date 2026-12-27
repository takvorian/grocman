<script setup lang="ts">
import { computed } from 'vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiBadge, UiColorMarker } from '@/shared/ui';
import type { StockLine } from './stockLines';

/**
 * W03.2: what a line is about. A product with its group and its tags (FM-K-4); an entry with its purchase and its state.
 * An entry unfolded below its product does not repeat the product, except for screen readers.
 */
const props = defineProps<{ line: StockLine; leadsToProduct: boolean }>();
const { t } = useText();
const format = useFormat();

const product = computed(() => props.line.row.product);
const purchase = computed(() => {
  const { purchasedOn, store } = props.line.entry?.entry ?? {};
  const bought = purchasedOn === undefined ? t('web.stock.entry') : t('web.stock.purchasedOn', [format.date(purchasedOn)]);
  return store === undefined ? bought : t('web.stock.purchasedAt', [bought, store.name]);
});
</script>

<template>
  <div v-if="!line.isPart" class="stock-product">
    <RouterLink v-if="leadsToProduct" :to="{ name: 'product', params: { id: product.id } }">{{ product.name }}</RouterLink>
    <span v-else>{{ product.name }}</span>
    <span v-if="line.row.productGroup !== undefined" class="stock-product__muted">{{ line.row.productGroup.name }}</span>
    <UiBadge v-if="!line.row.active" tone="muted">{{ t('web.stock.inactive') }}</UiBadge>
  </div>
  <ul v-if="!line.isPart && line.row.tags.length > 0" class="stock-product" :aria-label="t('web.stock.tags')">
    <li v-for="tag in line.row.tags" :key="tag.id"><UiColorMarker :color="tag.color" :label="tag.name" /></li>
  </ul>
  <div v-if="line.entry !== undefined" class="stock-product">
    <span v-if="line.isPart" class="visually-hidden">{{ product.name }}</span>
    <span class="stock-product__muted">{{ purchase }}</span>
    <UiColorMarker v-if="line.entry.entry.state !== undefined" :color="line.entry.entry.state.color"
      :label="line.entry.entry.state.name" />
  </div>
</template>

<style scoped>
.stock-product {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: var(--app-space-1) var(--app-space-2);
  padding: 0;
  margin: 0;
  list-style: none;
}

.stock-product__muted {
  font-size: 0.875rem;
  font-weight: 400;
  color: var(--app-text-muted);
}
</style>
