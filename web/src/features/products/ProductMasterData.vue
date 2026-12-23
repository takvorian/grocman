<script setup lang="ts">
import { FormActions, FormStatus } from '@/shared/form';
import ProductFacts from './ProductFacts.vue';
import ProductFields from './ProductFields.vue';
import type { ProductPage } from './productPage';
import ProductPictureField from './ProductPictureField.vue';
import type { Product } from './productsApi';

/** W04.2: the tab "master data": the form with MASTERDATA_WRITE, else the values as text; the picture below it. */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { panel, choices } = props.page;
const { form } = panel;
</script>

<template>
  <div class="product-data">
    <form v-if="choices !== undefined" class="product-data" novalidate @submit.prevent="panel.submit()">
      <ProductFields :form="form" :choices="choices" :product="product" />
      <FormStatus :form="form" />
      <FormActions :form="form" @cancel="form.reset()" />
    </form>
    <ProductFacts v-else :product="product" />
    <ProductPictureField :product="product" :page="page" />
  </div>
</template>

<style scoped>
.product-data {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
