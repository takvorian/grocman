<script setup lang="ts">
import { computed, watch } from 'vue';
import type { UnitRef } from '@/api';
import type { Form } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { ReferenceFailure, useReferenceList } from '@/shared/record';
import { UiCheckbox, UiDecimalField, UiSelectField, UiTextArea, UiTextField } from '@/shared/ui';
import { loadAllUnits } from '@/shared/units';
import type { ContainerTypeForm } from './containerTypeForm';
import { AMOUNT_FRACTION_DIGITS } from './limits';
import type { ContainerType } from './locationsApi';

/** W08.4: the fields of a container type, the same for a new one (dialog) and the chosen one (panel). */
const props = withDefaults(defineProps<{ form: Form<ContainerTypeForm, ContainerType>;
  /** The capacity unit it has now: offered also when inactive. */
  savedUnit?: UnitRef;
  /** What a changed tare means for the stock entries there are; a new type has none. */
  tareHint?: TextKey; }>(), { savedUnit: undefined, tareHint: () => textKey('web.locations.containerType.tareHint') });
const { t } = useText();
const units = useReferenceList(loadAllUnits);

/** An inactive unit is offered only where the container type already has it (as W07.2). */
const unitOptions = computed(() => {
  const own = props.savedUnit;
  const offered = units.records.value?.filter((unit) => unit.active || unit.id === own?.id)
    ?? (own === undefined ? [] : [own]);
  return offered.map((unit) => ({ value: String(unit.id),
    label: t('web.locations.containerType.unitOption', [unit.name, unit.abbreviation]) }));
});

/** "Both or neither" stands at the missing half, but a change of the other one mends it too. */
function recheck(changed: 'capacityAmount' | 'capacityUnitId', other: 'capacityAmount' | 'capacityUnitId'): void {
  watch(() => props.form.values[changed], () => {
    if (props.form.errorsOf(other).length > 0) {
      props.form.set(other, props.form.values[other]);
    }
  });
}
recheck('capacityAmount', 'capacityUnitId');
recheck('capacityUnitId', 'capacityAmount');
</script>

<template>
  <UiTextField v-bind="form.bind('name')" :label="t('web.locations.containerType.name')" required />
  <UiDecimalField v-bind="form.bind('tareWeight')" :label="t('web.locations.containerType.tareWeight')"
    :fraction-digits="AMOUNT_FRACTION_DIGITS" :min="0" :hint="t(tareHint)" required />
  <ReferenceFailure :list="units" :text="t('web.locations.containerType.unitsFailed')"
    :next-field="form.idOf('capacityUnitId')" />
  <div class="container-type-capacity">
    <UiDecimalField v-bind="form.bind('capacityAmount')" :label="t('web.locations.containerType.capacity')"
      :fraction-digits="AMOUNT_FRACTION_DIGITS" :min="0" />
    <UiSelectField v-bind="form.bind('capacityUnitId')" :label="t('web.locations.containerType.capacityUnit')"
      :options="unitOptions" :placeholder="units.loading.value ? t('web.locations.containerType.loadingUnits')
        : t('web.locations.containerType.noUnit')" />
  </div>
  <UiTextArea v-bind="form.bind('note')" :label="t('web.locations.containerType.note')" :rows="2" />
  <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.locations.containerType.active')" />
</template>

<style scoped>
.container-type-capacity {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(10rem, 1fr));
  gap: var(--app-space-3);
  align-items: start;
}
</style>
