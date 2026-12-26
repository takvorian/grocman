<script setup lang="ts">
import { isApiError } from '@/api';
import { useForm, type Form, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { RecordCreateDialog } from '@/shared/record';
import {
  createTransition, NEW_TRANSITION, noticeRefusedRecords, TRANSITION_LABELS, transitionBody, TransitionFields,
  transitionRules, useTransitionChoices, type Transition, type TransitionChoices, type TransitionForm,
  type TransitionLists,
} from '@/shared/transitions';

/** W09.2: a new state change; its product is chosen here. */
const props = defineProps<{ open: boolean; lists: TransitionLists }>();
const emit = defineEmits<{ close: []; created: [transition: Transition, save: LeaveRequests]; outdated: [] }>();
const { t } = useText();

const form: Form<TransitionForm, Transition> = useForm<TransitionForm, Transition>({
  id: 'transition-create',
  initial: NEW_TRANSITION,
  rules: transitionRules(() => choices),
  labels: TRANSITION_LABELS,
  async save(values) {
    try {
      return await createTransition({ ...transitionBody(values), productId: Number(values.productId) });
    } catch (error) {
      if (isApiError(error) && noticeRefusedRecords(choices, error)) {
        emit('outdated');
      }
      throw error;
    }
  },
});
const choices: TransitionChoices = useTransitionChoices(form, props.lists, () => undefined);
</script>

<template>
  <RecordCreateDialog :open="open" :title="t('web.states.transition.new')" :form="form" :initial="NEW_TRANSITION"
    @close="emit('close')" @created="(transition, save) => emit('created', transition, save)">
    <TransitionFields :form="form" :lists="lists" :choices="choices" with-product is-new />
  </RecordCreateDialog>
</template>
