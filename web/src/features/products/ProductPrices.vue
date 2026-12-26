<script setup lang="ts">
import { onMounted, useId, useTemplateRef } from 'vue';
import { useText } from '@/shared/i18n';
import { PageNote, SectionHead } from '@/shared/record';
import PriceHistory from './PriceHistory.vue';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';

/** W04.9: the tab "prices"; a cooked dish has none, and the tab says so (FM-PR-8). */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { t } = useText();
const headingId = useId();
const head = useTemplateRef<{ heading: HTMLElement | null }>('head');
onMounted(() => {
  if (head.value !== null) {
    props.page.arrived(head.value.heading);
  }
});
</script>

<template>
  <section v-if="product.kind === 'DISH'" class="product-prices" :aria-labelledby="headingId">
    <SectionHead :id="headingId" ref="head" :title="t('web.products.tab.prices')" />
    <PageNote>{{ t('web.products.prices.dish') }}</PageNote>
  </section>
  <PriceHistory v-else :product="product" :page="page" />
</template>

<style scoped>
.product-prices {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}
</style>
