<script setup lang="ts">
import { computed, onMounted, watch } from 'vue';
import { useReading } from '@/shared/composables/useReading';
import { useText } from '@/shared/i18n';
import { PageNote, ReferenceFailure } from '@/shared/record';
import { loadChildProducts, type Product } from './productsApi';
import { ProductsRoute, ProductTabName } from './routeNames';

/**
 * W04.6, FM-P-2, D73: the stock shown is that of this product alone; that of its child products or its parent is led
 * to.
 */
const props = defineProps<{ product: Product; nextField: string }>();
const { t } = useText();
const hasChildren = computed(() => props.product.usage.children > 0);
const children = useReading((signal) => loadChildProducts(props.product.id, signal));
onMounted(() => watch(hasChildren, (has) => {
  if (has) {
    void children.load();
  }
}, { immediate: true }));

const related = computed(() =>
  (props.product.parentProduct === undefined ? children.value.value ?? [] : [props.product.parentProduct]));
</script>

<template>
  <PageNote v-if="hasChildren || product.parentProduct !== undefined">
    {{ product.parentProduct === undefined ? t('web.products.stock.withoutChildren')
      : t('web.products.stock.withoutParent') }}
    <span v-if="related.length > 0" class="related-stock">
      <RouterLink v-for="{ id, name } in related" :key="id"
        :to="{ name: ProductsRoute.DETAIL, params: { id }, query: { tab: ProductTabName.STOCK } }">
        {{ name }}
      </RouterLink>
    </span>
  </PageNote>
  <ReferenceFailure :list="children" :text="t('web.products.stock.childrenFailed')" :next-field="nextField" />
</template>

<style scoped>
.related-stock {
  display: inline-flex;
  flex-wrap: wrap;
  gap: var(--app-space-1) var(--app-space-3);
}
</style>
