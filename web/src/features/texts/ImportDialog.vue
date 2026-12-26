<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue';
import { ErrorCode, isApiError, type ApiError, type LanguageDetailsResponse, type TextImportResponse } from '@/api';
import { confirm } from '@/shared/composables/confirmation';
import {
  serverFieldMessage, TRY_AGAIN, useDialogRequest, useStoredMessages, type StoredFieldMessage, type StoredText,
} from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { DIALOG_ACTIONS_CLASS, UiButton, UiDialog, UiFileField, UiMessage, UiSelectField } from '@/shared/ui';
import { IMPORT_MAX_BYTES, importTexts } from './textsApi';

/**
 * W25.4: import a properties or JSON file into one language. The server applies a file all or nothing and has no dry
 * run: the result (changed, unchanged, skipped, unknown keys) is shown after applying; a file with errors is applied
 * not at all, and the dialog says so and lists every rejected text with the server's reason. The size is checked
 * before uploading. The language is never assumed: a file named like an export (`texts_de.json`) of an existing
 * language chooses it, otherwise the user must; a file named for another existing language than the one chosen is
 * imported only after a question (default "cancel"). The dialog says that the import overwrites (D19). When the answer is
 * lost (network, timeout) the file may have been applied: the dialog says that the outcome is unknown, and the page
 * reloads its table and texts.
 */
const props = defineProps<{ open: boolean; languages: readonly LanguageDetailsResponse[] }>();
const emit = defineEmits<{ close: []; imported: [] }>();
const { t, locale } = useText();
const messages = useStoredMessages();
const format = useFormat();
const ACCEPT = '.properties,.json,text/plain,application/json';
/** The field error of an unreadable file names `content`, not a key. */
const CONTENT_FIELD = 'content';
const BYTES_PER_MEBIBYTE = 1024 * 1024;
/** The name of an exported file: `texts_<code>.<format>`. */
const EXPORT_NAME = /^texts_([^.]+)\.(?:properties|json)$/i;
/** The answer was lost: the server may have applied the file. */
const OUTCOME_UNKNOWN = [ErrorCode.NETWORK, ErrorCode.TIMEOUT];

const language = ref('');
/** The language was taken from a file name (not picked by the user): a file named otherwise takes it back. */
const languageFromFile = ref(false);
const languageErrors = ref<StoredFieldMessage[]>([]);
const file = ref<File | null>(null);
const fileErrors = ref<StoredFieldMessage[]>([]);
const result = ref<TextImportResponse>();
/** Nothing was imported: why, and the rejected texts by key with the server's reasons (in `language`). */
interface Refusal {
  reasons: readonly StoredText[];
  rejected: readonly { key: string; message: string }[];
  language: string;
}
const refusal = shallowRef<Refusal>();
const MESSAGE_ID = 'texts-import-message';
const { busy, run, close } = useDialogRequest({ messageId: MESSAGE_ID, refused: () => refusal.value !== undefined,
  close: () => emit('close') });
/** Q-I18N-3: the reasons are in another language than the page now: the keys alone are listed. */
const foreignReasons = computed(() => refusal.value !== undefined && refusal.value.rejected.length > 0
  && refusal.value.language !== locale.value);

watch(() => props.open, (open) => {
  if (open) {
    language.value = '';
    languageFromFile.value = false;
    languageErrors.value = [];
    file.value = null;
    fileErrors.value = [];
    result.value = undefined;
    refusal.value = undefined;
  }
});

/** The existing language a file is named for (`texts_de.json`), if any. */
function languageOf(chosen: File | null): LanguageDetailsResponse | undefined {
  const code = chosen === null ? undefined : EXPORT_NAME.exec(chosen.name)?.[1];
  return props.languages.find((entry) => entry.code.toLowerCase() === code?.toLowerCase());
}

/**
 * A file named like an export of an existing language chooses that language, unless the user picked one in this
 * dialog (M1-W0 (7)): that choice stays, and a file named for another language is asked about on import. A file named
 * otherwise clears a language that an earlier file chose, so that no file is imported into the language of another
 * one.
 */
watch(file, (chosen) => {
  const known = languageOf(chosen);
  const picked = language.value !== '' && !languageFromFile.value;
  if (picked) {
    return;
  }
  if (known !== undefined) {
    language.value = known.code;
    languageFromFile.value = true;
    languageErrors.value = [];
  } else if (languageFromFile.value) {
    language.value = '';
    languageFromFile.value = false;
  }
});

function chooseLanguage(code: string): void {
  language.value = code;
  languageFromFile.value = false;
}

/** W25.4: the file is named for another existing language than the one chosen: import it anyway? */
function confirmLanguage(chosen: File): Promise<boolean> {
  const named = languageOf(chosen);
  const target = props.languages.find((entry) => entry.code === language.value);
  if (named === undefined || target === undefined || named.code === target.code) {
    return Promise.resolve(true);
  }
  return confirm({ title: textKey('web.texts.importOtherLanguageTitle'), message: textKey('web.texts.importOtherLanguage'),
    args: [named.name, target.name], confirm: textKey('web.texts.importAnyway'), cancel: textKey('web.confirm.cancel'),
    destructive: true });
}

/** How many texts were rejected: one has a sentence of its own. */
function rejectedMessage(count: number): StoredText {
  return count === 1 ? { key: textKey('web.texts.importRejectedOne') }
    : { key: textKey('web.texts.importRejected'), args: [{ number: count }] };
}

function refused(error: ApiError, pageLanguage: string): void {
  const unreadable = error.fieldErrors.find((fieldError) => fieldError.field === CONTENT_FIELD);
  if (unreadable !== undefined) {
    fileErrors.value = [serverFieldMessage(unreadable, pageLanguage)];
    refusal.value = { reasons: [{ key: textKey('web.texts.importNothing') }], rejected: [], language: pageLanguage };
    return;
  }
  refusal.value = {
    reasons: error.fieldErrors.length > 0 ? [rejectedMessage(error.fieldErrors.length)]
      : [{ key: textKey('web.texts.importNothing') }, { text: error.detail, language: pageLanguage }],
    rejected: error.fieldErrors.map((fieldError) => ({ key: fieldError.field, message: fieldError.message })),
    language: pageLanguage,
  };
}

async function upload(): Promise<void> {
  result.value = undefined;
  refusal.value = undefined;
  fileErrors.value = [];
  languageErrors.value = language.value === '' ? [{ code: 'REQUIRED', key: textKey('web.texts.languageRequired') }] : [];
  if (file.value === null) {
    fileErrors.value = [{ code: 'REQUIRED', key: textKey('web.texts.fileRequired') }];
  }
  if (file.value === null || language.value === '') {
    document.getElementById(language.value === '' ? 'texts-import-language' : 'texts-import-file')?.focus();
    return;
  }
  if (file.value.size > IMPORT_MAX_BYTES) {
    fileErrors.value = [{ code: 'TOO_LARGE', key: textKey('web.texts.fileTooLarge'),
      args: [{ number: IMPORT_MAX_BYTES / BYTES_PER_MEBIBYTE }] }];
    return;
  }
  const chosen = file.value;
  if (await confirmLanguage(chosen)) {
    await run(() => send(chosen));
  }
}

async function send(chosen: File): Promise<void> {
  const pageLanguage = locale.value; // of the server's messages in the answer
  try {
    result.value = await importTexts(language.value, chosen);
    emit('imported');
  } catch (error) {
    if (!isApiError(error) || error.code === ErrorCode.UNAUTHENTICATED || error.code === ErrorCode.ABORTED) {
      throw error;
    }
    if (OUTCOME_UNKNOWN.some((code) => error.code === code)) {
      refusal.value = { reasons: [{ key: textKey('web.texts.importOutcomeUnknown') }], rejected: [],
        language: pageLanguage };
      emit('imported');
      return;
    }
    refused(error, pageLanguage);
  }
}
</script>

<template>
  <UiDialog :open="open" :title="t('web.texts.importTitle')" :close-label="t('web.dialog.close')" @close="close">
    <form class="texts-transfer" novalidate @submit.prevent="upload">
      <UiSelectField id="texts-import-language" :model-value="language" :label="t('web.texts.language')" required
        :placeholder="t('web.texts.chooseLanguage')" :errors="messages.fieldMessages(languageErrors, TRY_AGAIN)" :options="languages.map((entry) => ({ value: entry.code, label: t('web.texts.languageColumn', [entry.name, entry.code]) }))"
        @update:model-value="chooseLanguage" />
      <UiFileField id="texts-import-file" v-model="file" :label="t('web.texts.file')" :accept="ACCEPT"
        :hint="t('web.texts.importHint', [format.number(IMPORT_MAX_BYTES / BYTES_PER_MEBIBYTE)])" :errors="messages.fieldMessages(fileErrors, TRY_AGAIN)" />
      <p class="texts-transfer__hint">{{ t('web.texts.importOverwrite') }}</p>
      <UiMessage v-if="result !== undefined" tone="info">
        <span class="texts-transfer__result">
          <span>{{ t('web.texts.importDone') }}</span>
          <span>{{ t('web.texts.importChanged', [format.number(result.changed)]) }}</span>
          <span>{{ t('web.texts.importUnchanged', [format.number(result.unchanged)]) }}</span>
          <span>{{ t('web.texts.importSkipped', [format.number(result.skipped)]) }}</span>
          <span>{{ t('web.texts.importUnknown', [format.number(result.unknownKeys)]) }}</span>
        </span>
      </UiMessage>
      <div v-if="refusal !== undefined" :id="MESSAGE_ID" tabindex="-1">
        <UiMessage>
          <span class="texts-transfer__result">
            <span>{{ refusal.reasons.map((reason) => messages.text(reason, TRY_AGAIN)).join(' ') }}</span>
            <span v-if="foreignReasons">{{ t(TRY_AGAIN) }}</span>
            <ul v-if="refusal.rejected.length > 0" class="texts-transfer__rejected">
              <li v-for="entry in refusal.rejected" :key="entry.key">
                {{ foreignReasons ? entry.key : t('web.texts.importRejectedEntry', [entry.key, entry.message]) }}
              </li>
            </ul>
          </span>
        </UiMessage>
      </div>
      <div :class="['texts-transfer__actions', DIALOG_ACTIONS_CLASS]">
        <UiButton variant="secondary" :label="result === undefined ? t('web.form.cancel') : t('web.texts.importClose')"
          @click="close" />
        <UiButton type="submit" icon="upload" :label="t('web.texts.importStart')" :busy="busy" />
      </div>
    </form>
  </UiDialog>
</template>

<style>
.texts-transfer__result {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.texts-transfer__rejected {
  max-height: 12rem;
  margin: 0;
  padding-left: var(--app-space-4);
  overflow-y: auto;
  overflow-wrap: anywhere;
}
</style>
