<script setup lang="ts">
import { computed } from 'vue';
import { isApiError, type Ref as RecordRef } from '@/api';
import { useText } from '@/shared/i18n';
import { RecordDialog, useRecordDialog } from '@/shared/record';
import {
  NEW_TRANSITION, noticeRefusedRecords, TRANSITION_LABELS, transitionBody, transitionRules, transitionValues,
  useTransitionChoices, type TransitionChoices, type TransitionForm,
} from './transitionForm';
import TransitionFields from './TransitionFields.vue';
import { createTransition, loadTransition, updateTransition, type Transition, type TransitionLists } from './transitions';

/** W04.5: a state change of one product, new or changed. One instance per opening (`useRecordEditing`). */
const props = defineProps<{ product: RecordRef; transition?: Transition | undefined; lists: TransitionLists }>();
const emit = defineEmits<{ close: []; saved: []; changed: []; gone: [] }>();
const { t } = useText();

async function noticingRefusal(request: Promise<Transition>): Promise<Transition> {
  try {
    return await request;
  } catch (error) {
    if (isApiError(error)) {
      noticeRefusedRecords(choices, error);
    }
    throw error;
  }
}

const dialog = useRecordDialog<Transition, TransitionForm>({
  id: 'transition',
  record: props.transition,
  initial: { ...NEW_TRANSITION, productId: String(props.product.id) },
  rules: transitionRules(() => choices),
  labels: TRANSITION_LABELS,
  values: transitionValues,
  load: loadTransition,
  create: (values) => noticingRefusal(createTransition({ ...transitionBody(values), productId: props.product.id })),
  update: (id, values, version = 0) => noticingRefusal(updateTransition(id, { ...transitionBody(values), version })),
  events: { close: () => emit('close'), saved: () => emit('saved'), changed: () => emit('changed'),
    gone: () => emit('gone') },
});
const { form, record } = dialog;
const choices: TransitionChoices = useTransitionChoices(form, props.lists, () => record.value);
defineExpose({ confirmDiscard: dialog.confirmDiscard });

const title = computed(() => (record.value === undefined ? t('web.states.transition.newFor', [props.product.name])
  : t('web.states.transition.editFor', [props.product.name])));
</script>

<template>
  <RecordDialog :dialog="dialog" :title="title">
    <TransitionFields :form="form" :lists="lists" :choices="choices" :is-new="record === undefined" />
  </RecordDialog>
</template>
