<script setup lang="ts">
import { enumKey, useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';
import type { Product } from './productsApi';

/** FM-NU-4: what the server finds implausible in the saved nutrition table: hints, the values are saved all the same. */
defineProps<{ warnings: NonNullable<NonNullable<Product['nutrition']>['warnings']> }>();
const { t } = useText();
</script>

<template>
  <UiMessage v-if="warnings.length > 0" tone="info" politeness="polite">
    <p class="nutrition-warnings__title">{{ t('web.products.nutrition.warnings') }}</p>
    <ul class="nutrition-warnings__list">
      <li v-for="{ code } in warnings" :key="code">{{ t(enumKey('NutritionWarning', code)) }}</li>
    </ul>
  </UiMessage>
</template>

<style scoped>
.nutrition-warnings__title {
  margin: 0;
}

.nutrition-warnings__list {
  padding-inline-start: var(--app-space-4);
  margin: 0;
}
</style>
