<script setup lang="ts">
import { computed } from 'vue';
import { useForm, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { RecordCreateDialog, type ReferenceList } from '@/shared/record';
import ActionFields from './ActionFields.vue';
import { actionBody, actionRules, NEW_ACTION, offeredStates } from './actionForm';
import { createAction, type Action, type State } from './statesApi';

/** W09.1: a new action. */
const props = defineProps<{ open: boolean; states: ReferenceList<State> }>();
const emit = defineEmits<{ close: []; created: [action: Action, save: LeaveRequests] }>();
const { t } = useText();
const offered = computed(() => offeredStates(props.states.records.value, undefined));

const form = useForm({
  id: 'action-create',
  initial: NEW_ACTION,
  rules: actionRules(() => offered.value),
  save: (values) => createAction(actionBody(values)),
});
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.states.action.new')" :form="form" :initial="NEW_ACTION"
    @close="emit('close')" @created="(action, save) => emit('created', action, save)">
    <ActionFields :form="form" :states="states" :offered="offered" />
  </RecordCreateDialog>
</template>
