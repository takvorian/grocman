<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiColorMarker } from '@/shared/ui';
import type { ProductTag } from './productsApi';

/** FM-K-4: the tags of a product as coloured marks; one that is switched off says so. */
defineProps<{ tags: readonly ProductTag[] }>();
const { t } = useText();
</script>

<template>
  <ul class="product-tags" :aria-label="t('web.products.tags.label')">
    <li v-for="tag in tags" :key="tag.id">
      <UiColorMarker :color="tag.color" :label="tag.active ? tag.name : t('web.products.choice.inactive', [tag.name])" />
    </li>
  </ul>
</template>

<style scoped>
.product-tags {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1);
  padding: 0;
  margin: 0;
  list-style: none;
}
</style>
