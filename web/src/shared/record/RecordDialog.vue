<script setup lang="ts" generic="R, V extends object">
import { FormActions, FormStatus } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiDialog } from '@/shared/ui';
import type { RecordDialogState } from './recordDialog';

/** W07.2, W04.4: the dialog of `useRecordDialog` around the fields of its form (default slot). */
const props = withDefaults(defineProps<{
  dialog: RecordDialogState<R, V>;
  title: string;
  /** In place of "Save". */
  saveLabel?: string;
}>(), { saveLabel: undefined });
const emit = defineEmits<{
  /** A key pressed anywhere in the dialog, before its target gets it. */
  key: [event: KeyboardEvent];
}>();
defineSlots<{ default: () => unknown }>();
const { t } = useText();

/** What is typed or pasted while a save runs is not part of it. */
function refuseWhileSaving(event: Event): void {
  if (props.dialog.form.busy.value) {
    event.preventDefault();
  }
}
</script>

<template>
  <UiDialog open :title="title" :close-label="t('web.dialog.close')" @close="dialog.close()"
    @key="emit('key', $event)">
    <form class="record-dialog" novalidate @beforeinput.capture="refuseWhileSaving"
      @submit.prevent="dialog.submit()">
      <slot />
      <FormStatus :form="dialog.form" />
      <FormActions :form="dialog.form" :save-label="saveLabel" @cancel="dialog.close()" />
    </form>
  </UiDialog>
</template>

<style scoped>
.record-dialog {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
