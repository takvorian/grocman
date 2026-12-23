<script setup lang="ts">
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { RecordPanel, useRecordPanel, type RecordPanelProps } from '@/shared/record';
import { UiColorMarker } from '@/shared/ui';
import StateFields from './StateFields.vue';
import { NEW_STATE, STATE_RULES, stateBody, stateValues, type StateForm } from './stateForm';
import { loadState, updateState, type State } from './statesApi';

/** W09.1: the chosen state, edited with MASTERDATA_WRITE, else shown as text. */
const props = defineProps<RecordPanelProps>();
const emit = defineEmits<{ changed: [] }>();
const { t } = useText();
const format = useFormat();

const panel = useRecordPanel<State, StateForm>(props, {
  id: 'state',
  initial: NEW_STATE,
  rules: STATE_RULES,
  load: loadState,
  save: (id, values, { version }) => updateState(id, { ...stateBody(values), version }),
  values: stateValues,
  counts: ({ usage }) => ({ usage }),
  changed: () => emit('changed'),
});
defineExpose(panel.handle);
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite" :title="({ name }) => t('web.states.state.heading', [name])"
    :untitled="t('web.states.state.loading')" :not-found="t('web.states.state.notFound')">
    <template #fields><StateFields :form="panel.form" /></template>
    <template #facts="{ record }">
      <dt>{{ t('web.states.name') }}</dt>
      <dd>{{ record.name }}</dd>
      <dt>{{ t('web.states.state.color') }}</dt>
      <dd><UiColorMarker :color="record.color" :label="record.name" /></dd>
      <dt>{{ t('web.states.active') }}</dt>
      <dd>{{ record.active ? t('web.list.yes') : t('web.list.no') }}</dd>
    </template>
    <template #usage="{ record: { usage } }">
      {{ usage.total === 0 ? t('web.states.state.unused') : t('web.states.state.used', [
        format.number(usage.stockEntries), format.number(usage.actions), format.number(usage.transitions)]) }}
    </template>
  </RecordPanel>
</template>
