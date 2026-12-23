<script setup lang="ts" generic="R, V extends object">
import { FormActions, FormStatus } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiDialog } from '@/shared/ui';
import type { RecordDialogState } from './recordDialog';

/** W07.2, W04.4: the dialog of `useRecordDialog` around the fields of its form (default slot). */
defineProps<{ dialog: RecordDialogState<R, V>; title: string }>();
defineSlots<{ default: () => unknown }>();
const { t } = useText();
</script>

<template>
  <UiDialog open :title="title" :close-label="t('web.dialog.close')" @close="dialog.close()">
    <form class="record-dialog" novalidate @submit.prevent="dialog.submit()">
      <slot />
      <FormStatus :form="dialog.form" />
      <FormActions :form="dialog.form" @cancel="dialog.close()" />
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
