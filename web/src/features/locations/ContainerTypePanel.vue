<script setup lang="ts">
import { useSessionStore } from '@/app/stores/session';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { RecordPanel, useRecordPanel, type RecordPanelProps, type RecordPanelState } from '@/shared/record';
import ContainerTypeFields from './ContainerTypeFields.vue';
import {
  CONTAINER_TYPE_RULES, containerTypeValues, NEW_CONTAINER_TYPE, type ContainerTypeForm,
} from './containerTypeForm';
import { AMOUNT_FRACTION_DIGITS } from './limits';
import { loadContainerType, type ContainerType } from './locationsApi';
import { useTareQuestion } from './tareQuestion';
import TareQuestionDialog from './TareQuestionDialog.vue';

/** W08.4: the chosen container type, edited with MASTERDATA_WRITE, else shown as text. */
const props = defineProps<RecordPanelProps>();
const emit = defineEmits<{ changed: [] }>();
const { t } = useText();
const format = useFormat();
const session = useSessionStore();
const mayBook = (): boolean => session.holdsAny(['STOCK_BOOK']);
const tare = useTareQuestion(mayBook);

const panel: RecordPanelState<ContainerType, ContainerTypeForm> = useRecordPanel<ContainerType, ContainerTypeForm>(props, {
  id: 'container-type',
  initial: NEW_CONTAINER_TYPE,
  rules: CONTAINER_TYPE_RULES,
  load: loadContainerType,
  form: {
    ready: (values) => panel.routed.guard(() => tare.ready(panel.record.value, values)),
    failureText: () => (tare.hasMoreEntries() ? textKey('web.locations.tare.moreEntries') : undefined),
    offersReload: () => !tare.hasMoreEntries(),
  },
  save: (id, values, { version }) => tare.save(id, values, version),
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
      <ContainerTypeFields :form="panel.form" :saved-unit="containerType?.capacityUnit"
        :tare-hint="mayBook() ? textKey('web.locations.containerType.tareHintAsked') : textKey('web.locations.containerType.tareHint')" />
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
  <TareQuestionDialog v-if="tare.open.value !== undefined" :question="tare.open.value" />
</template>
