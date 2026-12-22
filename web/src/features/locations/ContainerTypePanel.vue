<script setup lang="ts">
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { RecordPanel, useRecordPanel, type RecordPanelProps } from '@/shared/record';
import ContainerTypeFields from './ContainerTypeFields.vue';
import {
  CONTAINER_TYPE_RULES, containerTypeBody, containerTypeValues, NEW_CONTAINER_TYPE, type ContainerTypeForm,
} from './containerTypeForm';
import { AMOUNT_FRACTION_DIGITS } from './limits';
import { loadContainerType, updateContainerType, type ContainerType } from './locationsApi';

/** W08.4: the chosen container type, edited with MASTERDATA_WRITE, else shown as text. */
const props = defineProps<RecordPanelProps>();
const emit = defineEmits<{ changed: [] }>();
const { t } = useText();
const format = useFormat();

const panel = useRecordPanel<ContainerType, ContainerTypeForm>(props, {
  id: 'container-type',
  initial: NEW_CONTAINER_TYPE,
  rules: CONTAINER_TYPE_RULES,
  load: loadContainerType,
  // M2 (W08.4, FM-CT-2): with stock entries, a change of `tareWeight` asks here, before sending, whether they change too.
  save: (id, values, { version }) => updateContainerType(id, { ...containerTypeBody(values), version }),
  values: containerTypeValues,
  counts: ({ usageCount }) => ({ usageCount }),
  changed: () => emit('changed'),
});
const { record: containerType } = panel;
defineExpose(panel.handle);
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite"
    :title="({ name }) => t('web.locations.containerType.heading', [name])"
    :untitled="t('web.locations.containerType.loading')" :not-found="t('web.locations.containerType.notFound')">
    <template #fields>
      <ContainerTypeFields :form="panel.form" :saved-unit="containerType?.capacityUnit" />
    </template>
    <template #facts="{ record }">
      <dt>{{ t('web.locations.containerType.name') }}</dt>
      <dd>{{ record.name }}</dd>
      <dt>{{ t('web.locations.containerType.tareWeight') }}</dt>
      <dd>{{ format.number(record.tareWeight, AMOUNT_FRACTION_DIGITS) }}</dd>
      <template v-if="record.capacityAmount !== undefined && record.capacityUnit !== undefined">
        <dt>{{ t('web.locations.containerType.capacity') }}</dt>
        <dd>{{ format.amount(record.capacityAmount, record.capacityUnit.abbreviation) }}</dd>
      </template>
      <template v-if="record.note !== undefined">
        <dt>{{ t('web.locations.containerType.note') }}</dt>
        <dd>{{ record.note }}</dd>
      </template>
      <dt>{{ t('web.locations.containerType.active') }}</dt>
      <dd>{{ record.active ? t('web.list.yes') : t('web.list.no') }}</dd>
    </template>
    <template #usage="{ record }">
      {{ record.usageCount === 0 ? t('web.locations.containerType.unused')
        : t('web.locations.containerType.used', [format.number(record.usageCount)]) }}
    </template>
  </RecordPanel>
</template>
