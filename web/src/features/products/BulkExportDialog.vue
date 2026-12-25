<script setup lang="ts">
import { shallowRef } from 'vue';
import { ErrorCode, isApiError } from '@/api';
import { TRY_AGAIN, useDialogRequest, useStoredMessages, type StoredText } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { downloadBlob, exportFileName } from '@/shared/list/csv';
import { DIALOG_ACTIONS_CLASS, UiButton, UiDialog, UiMessage } from '@/shared/ui';
import { exportProducts, type ExportQuery } from './bulkTransfer';

/**
 * W06.5: exports what the search and the filters of the table find, in its order, as the CSV file that can be imported
 * again. It is written by the server from the saved products: open changes are not in it, which is said beforehand.
 * Closing the dialog aborts a running export.
 */
const props = defineProps<{ query: () => ExportQuery; found: number; hasOpenChanges: boolean }>();
const emit = defineEmits<{ close: [] }>();
const { t, locale } = useText();
const format = useFormat();
const messages = useStoredMessages();
const failure = shallowRef<StoredText>();
const MESSAGE_ID = 'bulk-export-message';
const { busy, run, close } = useDialogRequest({ messageId: MESSAGE_ID, refused: () => failure.value !== undefined,
  close: () => emit('close'), abortable: true });

async function download(signal: AbortSignal): Promise<void> {
  failure.value = undefined;
  const language = locale.value;
  try {
    const file = await exportProducts(props.query(), signal);
    downloadBlob(exportFileName(t('web.products.title'), format.today()), file);
    emit('close');
  } catch (error) {
    if (!isApiError(error) || error.code === ErrorCode.ABORTED || error.code === ErrorCode.UNAUTHENTICATED) {
      throw error;
    }
    failure.value = error.detail === '' ? { key: textKey('web.products.bulk.export.failed') }
      : { text: error.detail, language };
  }
}
</script>

<template>
  <UiDialog open :title="t('web.products.bulk.export.title')" :close-label="t('web.dialog.close')" @close="close">
    <form class="bulk-export" novalidate @submit.prevent="run(download)">
      <p>{{ t('web.products.bulk.export.found', [format.number(found)]) }}</p>
      <p>{{ t('web.products.bulk.export.hint') }}</p>
      <UiMessage v-if="hasOpenChanges" tone="info" politeness="polite">{{ t('web.products.bulk.export.unsaved') }}</UiMessage>
      <div v-if="failure !== undefined" :id="MESSAGE_ID" tabindex="-1">
        <UiMessage>{{ messages.text(failure, TRY_AGAIN) }}</UiMessage>
      </div>
      <div :class="['bulk-export__actions', DIALOG_ACTIONS_CLASS]">
        <UiButton variant="secondary" :label="t('web.form.cancel')" @click="close" />
        <UiButton type="submit" icon="download" :label="t('web.products.bulk.export.download')" :busy="busy" />
      </div>
    </form>
  </UiDialog>
</template>

<style scoped>
.bulk-export {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.bulk-export p {
  margin: 0;
}

.bulk-export__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: var(--app-space-2);
}
</style>
