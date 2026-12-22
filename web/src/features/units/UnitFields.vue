<script setup lang="ts">
import { computed } from 'vue';
import type { Form } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { UNIT_KINDS } from '@/shared/i18n/dynamicKeys';
import { UiCheckbox, UiSelectField, UiTextArea, UiTextField } from '@/shared/ui';
import { UNIT_DECIMALS } from './limits';
import type { UnitForm } from './unitForm';
import type { Unit } from './unitsApi';

/** W07.1: the fields of a unit, the same for a new one (dialog) and the chosen one (panel). */
defineProps<{ form: Form<UnitForm, Unit> }>();
const { t } = useText();
const format = useFormat();

const kinds = computed(() => UNIT_KINDS.map((kind) => ({ value: kind, label: t(enumKey('UnitKind', kind)) })));
const decimals = computed(() => UNIT_DECIMALS.map((count) => ({ value: String(count), label: format.number(count) })));
</script>

<template>
  <div class="unit-fields">
    <UiTextField v-bind="form.bind('name')" :label="t('web.units.unit.name')" required />
    <UiTextField v-bind="form.bind('namePlural')" :label="t('web.units.unit.namePlural')" required />
    <UiTextField v-bind="form.bind('abbreviation')" :label="t('web.units.unit.abbreviation')" required />
    <UiSelectField v-bind="form.bind('kind')" :label="t('web.units.unit.kind')" :options="kinds"
      :placeholder="form.values.kind === '' ? t('web.units.unit.chooseKind') : undefined" required />
    <UiSelectField v-bind="form.bind('decimals')" :label="t('web.units.unit.decimals')" :options="decimals" required />
  </div>
  <UiTextArea v-bind="form.bind('description')" :label="t('web.units.unit.description')" :rows="2" />
  <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.units.unit.active')" />
</template>

<style scoped>
.unit-fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(11rem, 1fr));
  gap: var(--app-space-3);
  align-items: start;
}
</style>
