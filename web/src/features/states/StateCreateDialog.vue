<script setup lang="ts">
import { useForm, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { RecordCreateDialog } from '@/shared/record';
import StateFields from './StateFields.vue';
import { NEW_STATE, STATE_RULES, stateBody } from './stateForm';
import { createState, type State } from './statesApi';

/** W09.1: a new state. */
defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: []; created: [state: State, save: LeaveRequests] }>();
const { t } = useText();

const form = useForm({
  id: 'state-create',
  initial: NEW_STATE,
  rules: STATE_RULES,
  save: (values) => createState(stateBody(values)),
});
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.states.state.new')" :form="form" :initial="NEW_STATE"
    @close="emit('close')" @created="(state, save) => emit('created', state, save)">
    <StateFields :form="form" />
  </RecordCreateDialog>
</template>
