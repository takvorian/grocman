<script setup lang="ts">
import { computed } from 'vue';
import type { FieldBinding } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiButton, UiDecimalField, UiSelectField } from '@/shared/ui';
import { AMOUNT, type QuickAmount } from './amounts';
import type { UnitChoice } from './enterableUnits';

/**
 * W19.2, FM-U-5: an amount with its unit, and amounts to choose with one press. `amount` and `unit` are the bindings of the
 * form (`form.bind('lines[0].amount')`), so errors of the server land here; the unit's value is its id as text. The page puts
 * a chosen quick amount into the form (`quick`), which only fills in the fields and books nothing. A binding may carry `class` and
 * `hint` as well (the marks of a proposal).
 */
const props = withDefaults(defineProps<{
  amount: FieldBinding<string>;
  unit: FieldBinding<string>;
  /** What the unit can be (`useEnterableUnits`); one that is not offered stays named while it stands in the field. */
  units: readonly UnitChoice[];
  /** The units are still being read (`isLoading`): said beside the choice, which offers only what is known by then. */
  unitsLoading?: boolean;
  quickAmounts?: readonly QuickAmount[];
  label?: string;
  disabled?: boolean;
}>(), { quickAmounts: () => [], label: undefined, disabled: false });
const emit = defineEmits<{ quick: [choice: QuickAmount] }>();
const { t } = useText();
const labelOf = ({ name, abbreviation }: UnitChoice): string =>
  (name === abbreviation ? name : t('web.booking.amount.unitOption', [name, abbreviation]));
const options = computed(() => props.units.map((unit) => ({ value: String(unit.id),
  label: unit.notOffered === true ? t('web.booking.amount.unitGone', [labelOf(unit)]) : labelOf(unit) })));
const unitField = computed(() =>
  (props.unitsLoading ? { ...props.unit, hint: t('web.booking.amount.unitsLoading') } : props.unit));
const isChosen = ({ amount, unitId }: QuickAmount): boolean => props.amount.modelValue === amount
  && props.unit.modelValue === unitId;
</script>

<template>
  <div class="amount-fields">
    <div class="amount-fields__pair">
      <UiDecimalField v-bind="props.amount" :label="label ?? t('web.booking.amount.amount')"
        :fraction-digits="AMOUNT.fractionDigits" :min="0" :required="!disabled" :disabled="disabled" />
      <UiSelectField v-bind="unitField" :label="t('web.booking.amount.unit')" :options="options" :required="!disabled"
        :disabled="disabled" />
    </div>
    <div v-if="quickAmounts.length > 0 && !disabled" role="group" :aria-label="t('web.booking.amount.quick')"
      class="amount-fields__quick">
      <UiButton v-for="choice in quickAmounts" :key="choice.id" variant="secondary" :label="choice.label"
        :aria-pressed="isChosen(choice)" @click="emit('quick', choice)" />
    </div>
  </div>
</template>

<style scoped>
.amount-fields {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.amount-fields__pair {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 10rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}

.amount-fields__quick {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}
</style>
