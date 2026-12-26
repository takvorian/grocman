<script setup lang="ts">
import type { ComputedRef } from 'vue';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import {
  RecordPanel, useRecordPanel, type RecordPanelProps, type RecordPanelState, type ReferenceList,
} from '@/shared/record';
import { ACTION_ICON_NAMES } from '@/shared/transitions';
import { UiIcon } from '@/shared/ui';
import ActionFields from './ActionFields.vue';
import {
  actionBody, actionRules, actionValues, NEW_ACTION, savingAction, type ActionForm,
} from './actionForm';
import { useOfferedStates, type OfferedState } from './offeredStates';
import ProposedState from './ProposedState.vue';
import { loadAction, updateAction, type Action, type State } from './statesApi';

/** W09.1: the chosen action, edited with MASTERDATA_WRITE, else shown as text. */
const props = defineProps<RecordPanelProps & { states: ReferenceList<State> }>();
/** `statesOutdated`: the server refused the proposed state, so the states have changed. */
const emit = defineEmits<{ changed: []; statesOutdated: [] }>();
const { t } = useText();
const format = useFormat();

const panel: RecordPanelState<Action, ActionForm> = useRecordPanel<Action, ActionForm>(props, {
  id: 'action',
  initial: NEW_ACTION,
  rules: actionRules(() => offered.value),
  load: loadAction,
  save: (id, values, { version }) => savingAction(updateAction(id, { ...actionBody(values), version }),
    () => emit('statesOutdated')),
  values: actionValues,
  counts: ({ usage }) => ({ usage }),
  changed: () => emit('changed'),
});
const { record: action } = panel;
const offered: ComputedRef<OfferedState[]> = useOfferedStates(props.states, () => action.value?.defaultState,
  () => panel.form.values.defaultStateId);
defineExpose(panel.handle);
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite" :title="({ name }) => t('web.states.action.heading', [name])"
    :untitled="t('web.states.action.loading')" :not-found="t('web.states.action.notFound')">
    <template #fields><ActionFields :form="panel.form" :states="states" :offered="offered" /></template>
    <template #facts="{ record }">
      <dt>{{ t('web.states.name') }}</dt>
      <dd>{{ record.name }}</dd>
      <dt>{{ t('web.states.action.icon') }}</dt>
      <dd class="action-icon">
        <UiIcon :name="ACTION_ICON_NAMES[record.icon]" />{{ t(enumKey('ActionIcon', record.icon)) }}
      </dd>
      <dt>{{ t('web.states.action.defaultState') }}</dt>
      <dd>
        <ProposedState v-if="record.defaultState !== undefined" :state="record.defaultState"
          :states="states.records.value" />
        <template v-else>{{ t('web.states.action.noState') }}</template>
      </dd>
      <dt>{{ t('web.states.active') }}</dt>
      <dd>{{ record.active ? t('web.list.yes') : t('web.list.no') }}</dd>
    </template>
    <template #usage="{ record: { usage } }">
      {{ usage.total === 0 ? t('web.states.action.unused')
        : t('web.states.action.used', [format.number(usage.transitions)]) }}
    </template>
  </RecordPanel>
</template>

<style scoped>
.action-icon {
  display: flex;
  gap: var(--app-space-2);
  align-items: center;
}
</style>
