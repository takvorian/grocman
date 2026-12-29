<script setup lang="ts">
import { computed } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import type { Form } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton, UiDecimalField } from '@/shared/ui';
import { AMOUNT } from './limits';
import type { ProductChoices } from './productChoices';
import type { ProductForm } from './productForm';
import type { Product } from './productsApi';
import type { StockUnitAmount, StockUnitChange } from './stockUnitChange';

/**
 * W04.2, FM-U-6: an amount of a product in its stock unit. After a change of the unit it says what it was converted from, or
 * offers to go on without the amount that could not be converted.
 */
const props = defineProps<{
  form: Form<ProductForm, Product>;
  choices: ProductChoices;
  name: StockUnitAmount;
  label: string;
  change?: StockUnitChange | undefined;
}>();
const { t } = useText();
const format = useFormat();
const labelWithUnit = computed(() => {
  const unit = props.choices.stockUnit.value;
  return unit === undefined ? props.label : t('web.products.inUnit', [props.label, unit]);
});
const hint = computed(() => {
  const origin = props.change?.convertedFrom(props.name);
  return origin === undefined ? undefined : t('web.products.stockUnit.convertedFrom',
    [format.amount(origin.amount as `${number}`, props.choices.unitName(origin.unitId), AMOUNT.fractionDigits)]);
});
/** The button goes with its press. */
const leaveOut = (): Promise<void> => keepingFocus(() => props.change?.leaveOut(props.name));
</script>

<template>
  <UiDecimalField v-bind="form.bind(name)" :label="labelWithUnit" :fraction-digits="AMOUNT.fractionDigits" :min="0" :hint="hint" />
  <UiButton v-if="change?.isOpen(name)" class="stock-unit-amount__without" variant="quiet"
    :label="t('web.products.stockUnit.without', [label])" @click="leaveOut" />
</template>

<style scoped>
.stock-unit-amount__without {
  align-self: flex-start;
}
</style>
