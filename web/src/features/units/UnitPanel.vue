<script setup lang="ts">
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { RecordPanel, useRecordPanel, type RecordPanelProps } from '@/shared/record';
import UnitFields from './UnitFields.vue';
import { NEW_UNIT, UNIT_RULES, unitBody, unitValues, type UnitForm } from './unitForm';
import { loadUnit, updateUnit, type Unit } from './unitsApi';

/**
 * W07.1: the chosen unit, edited with MASTERDATA_WRITE, else shown as text. The slot takes what belongs to the unit
 * (its conversions, W07.2) and is there only while the unit is.
 */
const props = defineProps<RecordPanelProps>();
const emit = defineEmits<{ changed: [] }>();
defineSlots<{ default: (scope: { unit: Unit }) => unknown }>();
const { t } = useText();
const format = useFormat();

const panel = useRecordPanel<Unit, UnitForm>(props, {
  id: 'unit',
  initial: NEW_UNIT,
  rules: UNIT_RULES,
  load: loadUnit,
  save: (id, values, { version }) => updateUnit(id, { ...unitBody(values), version }),
  values: unitValues,
  counts: ({ usageCount }) => ({ usageCount }),
  changed: () => emit('changed'),
});
const { record: unit, routed } = panel;
defineExpose(panel.handle);
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite" :title="({ name }) => t('web.units.unit.heading', [name])"
    :untitled="t('web.units.unit.loading')" :not-found="t('web.units.unit.notFound')">
    <template #fields><UnitFields :form="panel.form" /></template>
    <template #facts="{ record }">
      <dt>{{ t('web.units.unit.name') }}</dt>
      <dd>{{ record.name }}</dd>
      <dt>{{ t('web.units.unit.namePlural') }}</dt>
      <dd>{{ record.namePlural }}</dd>
      <dt>{{ t('web.units.unit.abbreviation') }}</dt>
      <dd>{{ record.abbreviation }}</dd>
      <dt>{{ t('web.units.unit.kind') }}</dt>
      <dd>{{ t(enumKey('UnitKind', record.kind)) }}</dd>
      <dt>{{ t('web.units.unit.decimals') }}</dt>
      <dd>{{ format.number(record.decimals) }}</dd>
      <template v-if="record.description !== undefined">
        <dt>{{ t('web.units.unit.description') }}</dt>
        <dd>{{ record.description }}</dd>
      </template>
      <dt>{{ t('web.units.unit.active') }}</dt>
      <dd>{{ record.active ? t('web.list.yes') : t('web.list.no') }}</dd>
    </template>
    <template #usage="{ record }">
      {{ record.usageCount === 0 ? t('web.units.unit.unused')
        : t('web.units.unit.used', [format.number(record.usageCount)]) }}
    </template>
  </RecordPanel>
  <slot v-if="unit !== undefined && !routed.unavailable.value" :unit="unit" />
</template>
