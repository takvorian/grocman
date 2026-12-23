<script setup lang="ts" generic="R, V extends object">
import { FormActions, FormStatus, type Form, type LeaveRequests } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiDialog } from '@/shared/ui';

/**
 * W07.1, W08.1: the dialog of a new record around the fields of its form (default slot). It asks before input is lost,
 * stays open while it saves and is empty again after saving; the page then chooses the record
 * (`ChosenRecord.showCreated`).
 */
const props = defineProps<{ open: boolean; title: string; form: Form<V, R>; /** The values of a new record. */ initial: V }>();
const emit = defineEmits<{ close: []; created: [record: R, save: LeaveRequests] }>();
defineSlots<{ default: () => unknown }>();
const { t } = useText();

async function close(): Promise<void> {
  if (await props.form.confirmDiscard()) {
    emit('close');
  }
}

async function submit(): Promise<void> {
  const record = await props.form.submit();
  if (record !== undefined) {
    props.form.load(props.initial);
    emit('created', record, props.form);
  }
}
</script>

<template>
  <UiDialog :open="open" :title="title" :close-label="t('web.dialog.close')" @close="close">
    <form class="record-create" novalidate @submit.prevent="submit">
      <slot />
      <FormStatus :form="form" />
      <FormActions :form="form" :save-label="t('web.record.create')" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.record-create {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
