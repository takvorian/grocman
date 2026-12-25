<script setup lang="ts">
import { computed, useId, watch } from 'vue';
import { useReading } from '@/shared/composables/useReading';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { AMOUNT } from './limits';
import { loadNutritionOfOne } from './productConversionsApi';
import { NUTRIENTS } from './productForm';
import type { Product } from './productsApi';
import { ProductTabName } from './routeNames';

/**
 * W04.2, FM-NU-5: the saved nutrition values converted to one stock unit, as the server computes them; without a
 * conversion it says so and leads to the conversions, never an estimate. Nothing is shown without a nutrition table.
 */
const props = defineProps<{ product: Product }>();
const { t } = useText();
const format = useFormat();
const headingId = useId();

const table = computed(() => {
  const { nutrition } = props.product;
  return nutrition !== undefined && NUTRIENTS.some(({ field }) => nutrition[field] !== undefined) ? nutrition : undefined;
});
const reading = useReading((signal) => loadNutritionOfOne(props.product.id, props.product.stockUnit.id, signal));
const values = reading.value;
watch(() => props.product, () => {
  if (table.value !== undefined) {
    void reading.load();
  }
}, { immediate: true });

const facts = computed(() => {
  const read = values.value;
  return read === undefined ? [] : [
    ...NUTRIENTS.map(({ field, label }) => ({ label: t(label), value: read[field] })),
    { label: t('web.products.nutrition.energyKjLabel'), value: read.energyKj },
  ].filter(({ value }) => value !== undefined);
});
</script>

<template>
  <section v-if="table !== undefined" class="nutrition-per-unit" :aria-labelledby="headingId">
    <h3 :id="headingId" class="nutrition-per-unit__heading" tabindex="-1">
      {{ t('web.products.nutrition.perUnit', [format.amount(1, product.stockUnit.name)]) }}
    </h3>
    <ReferenceFailure :list="reading" :text="t('web.products.nutrition.perUnitFailed')" :next-field="headingId" />
    <dl v-if="values?.computable" class="nutrition-per-unit__values">
      <div v-for="{ label, value } in facts" :key="label">
        <dt>{{ label }}</dt>
        <dd>{{ format.number(value ?? 0, AMOUNT.fractionDigits) }}</dd>
      </div>
    </dl>
    <p v-else-if="values?.reason === 'NO_CONVERSION'" class="nutrition-per-unit__gap">
      {{ t('web.products.nutrition.noConversion', [product.stockUnit.name, table.refUnit.name]) }}
      <RouterLink :to="{ query: { tab: ProductTabName.CONVERSIONS } }">{{ t('web.products.nutrition.toConversions') }}</RouterLink>
    </p>
    <p v-else-if="values?.reason === 'OUT_OF_RANGE'" class="nutrition-per-unit__gap">
      {{ t('web.products.nutrition.outOfRange') }}
    </p>
  </section>
</template>

<style scoped>
.nutrition-per-unit {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.nutrition-per-unit__heading,
.nutrition-per-unit__gap {
  margin: 0;
  font-size: 1rem;
}

.nutrition-per-unit__values {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(11rem, 1fr));
  gap: var(--app-space-2) var(--app-space-3);
  margin: 0;
}

.nutrition-per-unit__values dt {
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.nutrition-per-unit__values dd {
  margin: 0;
}
</style>
