<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue';
import { useRoute } from 'vue-router';
import { FormActions, FormStatus } from '@/shared/form';
import ProductFacts from './ProductFacts.vue';
import ProductFields from './ProductFields.vue';
import type { ProductPage } from './productPage';
import ProductPictureField from './ProductPictureField.vue';
import type { Product } from './productsApi';
import ProductSources from './ProductSources.vue';
import { PURCHASE_UNIT_HASH } from './routeNames';

/**
 * W04.2: the tab "master data": the form with MASTERDATA_WRITE, else the values as text; the picture and the origin of
 * looked-up data below it.
 */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { panel, choices, stockUnitChange } = props.page;
const { form } = panel;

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
    <ProductPictureField :product="product" :page="page" />
    <ProductSources :product="product" />
  </div>
</template>

<style scoped>
.product-data {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
