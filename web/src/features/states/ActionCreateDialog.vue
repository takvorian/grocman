<script setup lang="ts">
import type { ComputedRef } from 'vue';
import { useForm, type Form, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { RecordCreateDialog, type ReferenceList } from '@/shared/record';
import ActionFields from './ActionFields.vue';
import { actionBody, actionRules, NEW_ACTION, savingAction, type ActionForm } from './actionForm';
import { useOfferedStates, type OfferedState } from './offeredStates';
import { createAction, type Action, type State } from './statesApi';

/** W09.1: a new action. */
const props = defineProps<{ open: boolean; states: ReferenceList<State> }>();
/** `statesOutdated`: the server refused the proposed state, so the states have changed. */
const emit = defineEmits<{ close: []; created: [action: Action, save: LeaveRequests]; statesOutdated: [] }>();
const { t } = useText();

const form: Form<ActionForm, Action> = useForm<ActionForm, Action>({
  id: 'action-create',
  initial: NEW_ACTION,
  rules: actionRules(() => offered.value),
  save: (values) => savingAction(createAction(actionBody(values)), () => emit('statesOutdated')),
});
const offered: ComputedRef<OfferedState[]> = useOfferedStates(props.states, () => undefined,
  () => form.values.defaultStateId);
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.states.action.new')" :form="form" :initial="NEW_ACTION"
    @close="emit('close')" @created="(action, save) => emit('created', action, save)">
    <ActionFields :form="form" :states="states" :offered="offered" />
  </RecordCreateDialog>
</template>
