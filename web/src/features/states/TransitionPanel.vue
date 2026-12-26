<script setup lang="ts">
import { isApiError } from '@/api';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { PageNote, RecordPanel, useRecordPanel, type RecordPanelProps, type RecordPanelState } from '@/shared/record';
import {
  NEW_TRANSITION, noticeRefusedRecords, TRANSITION_LABELS, transitionBody, TransitionFields, transitionRules,
  transitionValues, updateTransition, useTransitionChoices, useTransitionText, type Transition, type TransitionChoices,
  type TransitionForm, type TransitionLists,
} from '@/shared/transitions';
import { FACTOR_FRACTION_DIGITS } from '@/shared/units';
import { UiButton } from '@/shared/ui';
import { loadNamedTransition, named, type NamedTransition } from './transitionRecords';

/** W09.2: the chosen state change of a product, edited with MASTERDATA_WRITE, else shown as text. */
const props = defineProps<RecordPanelProps & { lists: TransitionLists }>();
const emit = defineEmits<{
  changed: [];
  /** The server refused a record the page still offered. */
  outdated: [];
  /** W09.3 "also for …". */
  copy: [transition: Transition];
}>();
const { t } = useText();
const format = useFormat();
const text = useTransitionText();

async function save(id: number, values: TransitionForm, version = 0): Promise<NamedTransition> {
  try {
    return named(await updateTransition(id, { ...transitionBody(values), version }));
  } catch (error) {
    if (isApiError(error) && noticeRefusedRecords(choices, error)) {
      emit('outdated');
    }
    throw error;
  }
}

const panel: RecordPanelState<NamedTransition, TransitionForm> = useRecordPanel<NamedTransition, TransitionForm>(props, {
  id: 'transition',
  initial: NEW_TRANSITION,
  rules: transitionRules(() => choices),
  labels: TRANSITION_LABELS,
  load: loadNamedTransition,
  save: (id, values, { version }) => save(id, values, version),
  values: transitionValues,
  // what the names it shows are now; the form keeps the ids
  counts: ({ product, action, fromState, toState, name }) => ({ product, action, fromState, toState, name }),
  changed: () => emit('changed'),
});
const { record: transition, form } = panel;
const choices: TransitionChoices = useTransitionChoices(form, props.lists, () => transition.value);
defineExpose(panel.handle);
</script>

<template>
  <RecordPanel :panel="panel" :can-write="canWrite" :title="text.name" :untitled="t('web.states.transition.loading')"
    :not-found="t('web.states.transition.notFound')">
    <template #fields><TransitionFields :form="form" :lists="lists" :choices="choices" /></template>
    <template #facts="{ record }">
      <dt>{{ t('web.states.transition.product') }}</dt>
      <dd>{{ text.current(lists.products, record.product) }}</dd>
      <dt>{{ t('web.states.transition.action') }}</dt>
      <dd>{{ text.current(lists.actions, record.action) }}</dd>
      <dt>{{ t('web.states.transition.fromState') }}</dt>
      <dd>
        {{ record.fromState === undefined ? t('web.states.transition.fresh')
          : text.current(lists.states, record.fromState) }}
      </dd>
      <dt>{{ t('web.states.transition.toState') }}</dt>
      <dd>{{ text.current(lists.states, record.toState) }}</dd>
      <dt>{{ t('web.states.transition.dueMode') }}</dt>
      <dd>{{ text.due(record) }}</dd>
      <dt>{{ t('web.states.transition.targetLocation') }}</dt>
      <dd>
        {{ record.targetLocation === undefined ? t('web.states.transition.staysThere')
          : text.current(lists.locations, record.targetLocation) }}
      </dd>
      <dt>{{ t('web.states.transition.yieldFactor') }}</dt>
      <dd>{{ format.number(record.yieldFactor, FACTOR_FRACTION_DIGITS) }}</dd>
    </template>
    <template v-if="canWrite" #beside="{ record }">
      <div>
        <UiButton variant="secondary" :label="t('web.states.transition.copy.action')"
          :disabled="panel.busy.value || form.dirty.value" @click="emit('copy', record)" />
      </div>
      <PageNote v-if="form.dirty.value">{{ t('web.states.transition.copy.saveFirst') }}</PageNote>
    </template>
  </RecordPanel>
</template>
