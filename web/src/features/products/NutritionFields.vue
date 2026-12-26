<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiDecimalField } from '@/shared/ui';
import { useMarkedFields } from './givenValues';
import { AMOUNT } from './limits';
import NutritionWarnings from './NutritionWarnings.vue';
import type { ProductChoices } from './productChoices';
import { NUTRIENTS, nutritionValues, type ProductForm } from './productForm';
import type { Product } from './productsApi';
import ReferenceSelect from './ReferenceSelect.vue';

/**
 * FM-NU-1, FM-NU-2: the nutrition table for a reference amount. What the server derives from the saved values, kJ and
 * the warnings (FM-NU-4), is shown while the form still has these values.
 */
const props = defineProps<{ form: Form<ProductForm, Product>; choices: ProductChoices; product?: Product }>();
const { t } = useText();
const format = useFormat();
const { bind } = useMarkedFields(() => props.form);

const saved = computed(() => props.product?.nutrition);
const energyHint = computed(() => {
  const kcal = props.form.values.nutrition.energyKcal;
  if (kcal === '') {
    return undefined;
  }
  return saved.value?.energyKj !== undefined && kcal === nutritionValues(saved.value).energyKcal
    ? t('web.products.nutrition.energyKj', [format.number(saved.value.energyKj)])
    : t('web.products.nutrition.energyKjAfterSaving');
});
const warnings = computed(() => {
  const values = nutritionValues(saved.value);
  return Object.entries(props.form.values.nutrition).every(([field, value]) => value === values[field as keyof typeof values])
    ? saved.value?.warnings ?? [] : [];
});

function pathOf(field: (typeof NUTRIENTS)[number]['field']): string {
  return `nutrition.${field}`;
}

const hintOf = (field: (typeof NUTRIENTS)[number]['field']): string | undefined =>
  (field === 'energyKcal' ? energyHint.value : undefined);
</script>

<template>
  <NutritionWarnings :warnings="warnings" />
  <p class="nutrition__note">{{ t('web.products.nutrition.note') }}</p>
  <div class="nutrition__grid">
    <UiDecimalField v-bind="bind('nutrition.refAmount')" :label="t('web.products.nutrition.refAmount')"
      :fraction-digits="AMOUNT.fractionDigits" :min="0" />
    <div>
      <ReferenceSelect :form="form" :choices="choices" name="nutrition.refUnitId"
        :label="t('web.products.nutrition.refUnit')" :none="t('web.products.nutrition.refUnitDefault')" />
    </div>
  </div>
  <div class="nutrition__grid">
    <UiDecimalField v-for="{ field, label } in NUTRIENTS" :key="field" v-bind="bind(pathOf(field), hintOf(field))"
      :label="t(label)" :fraction-digits="AMOUNT.fractionDigits" :min="0" />
  </div>
</template>

<style scoped>
.nutrition__note {
  margin: 0;
  color: var(--app-text-muted);
}

.nutrition__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(11rem, 1fr));
  gap: var(--app-space-3);
  align-items: start;
}
</style>
