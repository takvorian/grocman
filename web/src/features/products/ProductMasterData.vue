<script setup lang="ts">
import { computed, onMounted, useTemplateRef } from 'vue';
import { useRoute } from 'vue-router';
import { useSessionStore } from '@/app/stores/session';
import { FormActions, FormStatus } from '@/shared/form';
import ProductFacts from './ProductFacts.vue';
import ProductFields from './ProductFields.vue';
import ProductKeyFigures from './ProductKeyFigures.vue';
import type { ProductPage } from './productPage';
import ProductPictureField from './ProductPictureField.vue';
import type { Product } from './productsApi';
import ProductSources from './ProductSources.vue';
import { PURCHASE_UNIT_HASH } from './routeNames';

/**
 * W04.2: the tab "master data": the form with MASTERDATA_WRITE, else the values as text; the picture with the key
 * figures beside it, and the origin of looked-up data, below it.
 */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { panel, choices, stockUnitChange } = props.page;
const { form } = panel;
const session = useSessionStore();
const mayReadStock = computed(() => session.holdsAny(['STOCK_READ']));

const route = useRoute();
const root = useTemplateRef<HTMLElement>('root');
/** The barcodes lead to the purchase unit (D40 (e)), everything else to the first group. */
onMounted(() => props.page.arrived((route.hash === PURCHASE_UNIT_HASH
  ? document.getElementById(form.idOf('purchaseUnitId')) : null)
  ?? root.value?.querySelector<HTMLElement>('[data-focus-home]') ?? null));
</script>

<template>
  <div ref="root" class="product-data">
    <form v-if="choices !== undefined" class="product-data" novalidate @submit.prevent="panel.submit()">
      <ProductFields :form="form" :choices="choices" :product="product" :stock-unit-change="stockUnitChange" />
      <FormStatus :form="form" />
      <FormActions :form="form" @cancel="form.reset()" />
    </form>
    <ProductFacts v-else :product="product" />
    <div class="product-data__beside">
      <ProductPictureField :product="product" :page="page" />
      <ProductKeyFigures v-if="mayReadStock" :product="product" :reading="page.figures.reading" />
    </div>
    <ProductSources :product="product" />
  </div>
</template>

<style scoped>
.product-data {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.product-data__beside {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 24rem), 1fr));
  gap: var(--app-space-4);
  align-items: start;
}

.product-data__beside:empty {
  display: none;
}
</style>
