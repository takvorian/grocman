<script setup lang="ts">
import { nextTick, shallowRef } from 'vue';
import { ErrorCode, isApiError } from '@/api';
import { isRefusal } from '@/shared/composables/lostAnswer';
import {
  serverFieldMessage, TRY_AGAIN, useDialogRequest, useStoredMessages, type StoredFieldMessage, type StoredText,
} from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { UiButton, UiDialog, UiMessage, UiTextField } from '@/shared/ui';
import { testService, type BarcodeService, type ServiceTest } from './servicesApi';
import ServiceTestResult from './ServiceTestResult.vue';

/**
 * W23.3 "Test with barcode": asks one service, active or not, and shows the raw answer beside what was read from it.
 * The server tests the saved settings, so the dialog says when the form beside the list has others (`unsaved`). The
 * request changes nothing: closing the dialog ends it. One instance per opening (`:key`).
 */
const props = defineProps<{ service: BarcodeService; unsaved: boolean }>();
const emit = defineEmits<{ close: []; /** Someone else deleted the service. */ gone: [] }>();
/** Kept by the page, so that the next test starts with the same barcode. */
const barcode = defineModel<string>('barcode', { required: true });
const { t, locale } = useText();
const messages = useStoredMessages();

const FIELD_ID = 'barcode-service-test-barcode';
const MESSAGE_ID = 'barcode-service-test-message';
const failure = shallowRef<StoredText>();
const fieldErrors = shallowRef<readonly StoredFieldMessage[]>([]);
const result = shallowRef<{ barcode: string; test: ServiceTest }>();
const { busy, run, close } = useDialogRequest({ messageId: MESSAGE_ID, refused: () => failure.value !== undefined,
  close: () => emit('close'), abortable: true });

function typed(text: string): void {
  barcode.value = text;
  fieldErrors.value = [];
}

async function ask(signal: AbortSignal): Promise<void> {
  failure.value = undefined;
  fieldErrors.value = [];
  if (barcode.value.trim() === '') {
    fieldErrors.value = [{ code: 'REQUIRED', key: textKey('web.form.required') }];
    return;
  }
  const language = locale.value; // of the server's messages in the answer
  const tested = barcode.value.trim();
  try {
    result.value = { barcode: tested, test: await testService(props.service.id, tested, signal) };
  } catch (error) {
    if (!isApiError(error) || error.code === ErrorCode.ABORTED) {
      throw error;
    }
    result.value = undefined; // of another barcode or of settings that are gone
    if (!isRefusal(error)) {
      failure.value = { key: textKey('web.barcodeSettings.test.failed') };
    } else if (error.code === ErrorCode.NOT_FOUND) {
      failure.value = { key: textKey('web.barcodeSettings.test.gone') };
      emit('gone');
    } else {
      fieldErrors.value = error.errorsOf('barcode').map((violation) => serverFieldMessage(violation, language));
      failure.value = fieldErrors.value.length > 0 ? undefined : { text: error.detail, language };
    }
  }
}

async function start(): Promise<void> {
  await run(ask);
  if (fieldErrors.value.length > 0) {
    await nextTick();
    document.getElementById(FIELD_ID)?.focus();
  }
}
</script>

<template>
  <UiDialog open size="large" :title="t('web.barcodeSettings.test.title', [service.name])"
    :close-label="t('web.dialog.close')" @close="close">
    <div class="service-test">
      <p class="service-test__hint">{{ t('web.barcodeSettings.test.hint') }}</p>
      <UiMessage v-if="unsaved" tone="info" politeness="polite">{{ t('web.barcodeSettings.test.unsaved') }}</UiMessage>
      <form class="service-test__form" novalidate @submit.prevent="start">
        <UiTextField :id="FIELD_ID" :model-value="barcode" class="service-test__barcode"
          :label="t('web.barcodeSettings.test.barcode')" :hint="t('web.barcodeSettings.test.barcodeHint')"
          :errors="messages.fieldMessages(fieldErrors, TRY_AGAIN)" autocomplete="off" autocapitalize="off"
          :spellcheck="false" required data-takes-scans @update:model-value="typed" />
        <UiButton type="submit" :label="t('web.barcodeSettings.test.start')" :busy="busy" />
      </form>
      <div v-if="failure !== undefined" :id="MESSAGE_ID" tabindex="-1">
        <UiMessage>{{ messages.text(failure, TRY_AGAIN) }}</UiMessage>
      </div>
      <ServiceTestResult :service="service" :running="busy" :result="result" />
    </div>
  </UiDialog>
</template>

<style scoped>
.service-test {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.service-test__hint {
  margin: 0;
  color: var(--app-text-muted);
}

.service-test__form {
  display: grid;
  grid-template-columns: minmax(0, 20rem) max-content;
  gap: var(--app-space-3);
  /* the button stands beside the input, whatever is said below it */
  align-items: start;
}

.service-test__form > :last-child {
  margin-top: 1.5rem;
}
</style>
