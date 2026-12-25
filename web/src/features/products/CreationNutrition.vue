<script setup lang="ts">
import { computed, ref, useId } from 'vue';
import type { SuggestedNutritionResponse } from '@/api';
import type { Form } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { UiButton, UiMessage } from '@/shared/ui';
import { AMOUNT } from './limits';
import NutritionFields from './NutritionFields.vue';
import type { ProductChoices } from './productChoices';
import type { ProductForm } from './productForm';
import type { Product } from './productsApi';
import ProductSection from './ProductSection.vue';

/**
 * W05.2, FM-NU-3: the nutrition table of a new product, folded away until it is wanted. What the barcode search found is
 * named with its reference amount, also while it is folded; where the service states another one than the values are
 * entered for (D41 k: "per 100 g" of a drink sold in ml), it asks to compare with the package.
 */
const props = defineProps<{
  form: Form<ProductForm, Product>;
  choices: ProductChoices;
  /** What the barcode search found and the form still has. */
  found: SuggestedNutritionResponse | undefined;
}>();
const { t } = useText();
const format = useFormat();
const id = useId();
const open = ref(false);

const reference = computed(() => (props.found === undefined ? ''
  : format.amount(props.found.reference.amount, props.found.reference.unit.abbreviation, AMOUNT.fractionDigits)));
</script>

<template>
  <ProductSection :title="t('web.products.nutrition.title')">
    <p v-if="found !== undefined" class="creation-nutrition__found">{{ t('web.lookup.nutrition.found', [reference]) }}</p>
    <UiMessage v-if="found?.statedReference !== undefined" tone="info" politeness="polite">
      {{ t('web.lookup.nutrition.otherReference', [t(enumKey('StatedReference', found.statedReference)), reference]) }}
    </UiMessage>
    <div>
      <UiButton variant="secondary" :aria-expanded="open" :aria-controls="id" :label="open ? t('web.lookup.nutrition.hide') : t('web.lookup.nutrition.show')"
        @click="open = !open" />
    </div>
    <div :id="id" class="creation-nutrition__fields">
      <NutritionFields v-if="open" :form="form" :choices="choices" />
    </div>
  </ProductSection>
</template>

<style scoped>
.creation-nutrition__found {
  margin: 0;
}

.creation-nutrition__fields {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.creation-nutrition__fields:empty {
  display: none;
}
</style>
