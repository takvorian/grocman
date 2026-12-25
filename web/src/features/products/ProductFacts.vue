<script setup lang="ts">
import { computed } from 'vue';
import NutritionPerUnit from './NutritionPerUnit.vue';
import NutritionWarnings from './NutritionWarnings.vue';
import { useProductFacts } from './productFacts';
import type { Product } from './productsApi';
import ProductSection from './ProductSection.vue';

/** W04.2, Q-SEC-7: the master data of a product as text, without the permission to change them. */
const props = defineProps<{ product: Product }>();
const factsOf = useProductFacts();
const groups = computed(() => factsOf(props.product));
</script>

<template>
  <NutritionWarnings :warnings="product.nutrition?.warnings ?? []" />
  <div class="product-facts">
    <ProductSection v-for="{ title, facts, isNutrition } in groups" :key="title" :title="title">
      <dl class="product-facts__list">
        <template v-for="{ label, value } in facts" :key="label">
          <dt>{{ label }}</dt>
          <dd>{{ value }}</dd>
        </template>
      </dl>
      <NutritionPerUnit v-if="isNutrition" :product="product" />
    </ProductSection>
  </div>
</template>

<style scoped>
.product-facts {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 22rem), 1fr));
  gap: var(--app-space-4);
  align-items: start;
}

.product-facts__list {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: var(--app-space-1) var(--app-space-4);
  margin: 0;
}

.product-facts__list dt {
  color: var(--app-text-muted);
}

.product-facts__list dd {
  margin: 0;
  overflow-wrap: anywhere;
}
</style>
