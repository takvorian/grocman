<script setup lang="ts">
import { ref, shallowRef, watch } from 'vue';
import { ErrorCode, isApiError, type LanguageDetailsResponse } from '@/api';
import { TRY_AGAIN, useDialogRequest, useStoredMessages, type StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { downloadText } from '@/shared/list/csv';
import { DIALOG_ACTIONS_CLASS, UiButton, UiDialog, UiMessage, UiSelectField } from '@/shared/ui';
import { exportTexts, FALLBACK, TRANSFER_FORMATS, type TransferFormat } from './textsApi';

/**
 * W25.4: export the texts of one language as properties or JSON, for translating outside the application. The file
 * is downloaded as the server sent it, under its name (`texts_<code>.<format>`). Closing the dialog aborts a running
 * export: it changes nothing on the server.
 */
const props = defineProps<{ open: boolean; languages: readonly LanguageDetailsResponse[] }>();
const emit = defineEmits<{ close: [] }>();
const { t, locale } = useText();
const messages = useStoredMessages();
const language = ref(FALLBACK);
const format = ref<TransferFormat>('properties');
const failure = shallowRef<StoredText>();
const MESSAGE_ID = 'texts-export-message';
const { busy, run, close } = useDialogRequest({ messageId: MESSAGE_ID, refused: () => failure.value !== undefined,
  close: () => emit('close'), abortable: true });
const FORMAT_LABELS = { properties: 'web.texts.formatProperties', json: 'web.texts.formatJson' } as const;

watch(() => props.open, (open) => {
  if (open) {
    failure.value = undefined;
  }
});

async function download(signal: AbortSignal): Promise<void> {
  failure.value = undefined;
  const pageLanguage = locale.value; // of the server's message in the answer
  try {
    const file = await exportTexts(language.value, format.value, signal);
    downloadText(file.fileName, file.content, file.mimeType);
    emit('close');
  } catch (error) {
    if (!isApiError(error) || error.code === ErrorCode.ABORTED) {
      throw error;
    }
    failure.value = error.detail === '' ? { key: textKey('web.texts.transferFailed') }
      : { text: error.detail, language: pageLanguage };
  }
}
</script>

<template>
  <UiDialog :open="open" :title="t('web.texts.exportTitle')" :close-label="t('web.dialog.close')" @close="close">
    <form id="texts-export" class="texts-transfer" novalidate @submit.prevent="run(download)">
      <UiSelectField id="texts-export-language" v-model="language" :label="t('web.texts.language')"
        :options="languages.map((entry) => ({ value: entry.code, label: t('web.texts.languageColumn', [entry.name, entry.code]) }))" />
      <UiSelectField id="texts-export-format" :model-value="format" :label="t('web.texts.format')"
        :options="TRANSFER_FORMATS.map((value) => ({ value, label: t(FORMAT_LABELS[value]) }))"
        @update:model-value="format = $event as TransferFormat" />
      <p class="texts-transfer__hint">{{ t('web.texts.exportHint') }}</p>
      <div v-if="failure !== undefined" :id="MESSAGE_ID" tabindex="-1">
        <UiMessage>{{ messages.text(failure, TRY_AGAIN) }}</UiMessage>
      </div>
      <div :class="['texts-transfer__actions', DIALOG_ACTIONS_CLASS]">
        <UiButton variant="secondary" :label="t('web.form.cancel')" @click="close" />
        <UiButton type="submit" icon="download" :label="t('web.texts.download')" :busy="busy" />
      </div>
    </form>
  </UiDialog>
</template>

<style>
.texts-transfer {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.texts-transfer__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: var(--app-space-2);
}

.texts-transfer__hint {
  margin: 0;
  color: var(--app-text-muted);
}
</style>
