<script setup lang="ts">
import { computed, onScopeDispose, ref, shallowRef, watch } from 'vue';
import { ErrorCode, isApiError, type ApiError, type ProductImportResponse } from '@/api';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import {
  serverFieldMessage, trackUnsavedChanges, TRY_AGAIN, useDialogRequest, useStoredMessages, type StoredFieldMessage,
  type StoredText,
} from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import type { GridColumn } from '@/shared/list/grid';
import { DIALOG_ACTIONS_CLASS, UiButton, UiDialog, UiFileField, UiMessage } from '@/shared/ui';
import {
  countsOf, IMPORT_ACCEPT, IMPORT_MAX_BYTES, IMPORT_MAX_MEBIBYTES, importProducts, type ImportRow,
} from './bulkTransfer';
import ImportRows from './ImportRows.vue';
import type { Product } from './productsApi';

/**
 * W06.5: imports a CSV file of products, all or nothing. The file is checked first (`dryRun`): the preview names what
 * would happen to every row. "Import" checks it once more, since the import itself does not notice what someone else
 * has saved since: if the products lead to anything else than the preview showed, the new preview is shown instead,
 * and nothing is imported. The answer is shown again. Not while the table has open changes (`blocked`): they were made
 * against states the import replaces.
 */
defineProps<{ columns: readonly GridColumn<Product>[]; blocked: boolean }>();
const emit = defineEmits<{ close: []; imported: [] }>();
const { t, locale } = useText();
const format = useFormat();
const messages = useStoredMessages();
const FILE_ID = 'bulk-import-file';
const RESULT_ID = 'bulk-import-result';
const FILE_FIELD = 'file';
const ENTRY = /^rows\[(\d+)\]\.(.+)$/;

/** What is known of the rows of the file, and what that means. */
interface Result {
  rows: readonly ImportRow[];
  headline: StoredText;
  /** The file is in: nothing is left to do. */
  imported: boolean;
  /** The language the messages in the rows are written in. */
  language: string;
  differing: ReadonlySet<number>;
}

const file = ref<File | null>(null);
const fileErrors = shallowRef<readonly StoredFieldMessage[]>([]);
/** The bytes that were checked: the same are imported, whatever happens to the file on the disk. */
const checked = shallowRef<File>();
const result = shallowRef<Result>();
/** Why there is no result. */
const failure = shallowRef<readonly StoredText[]>();
const counts = computed(() => countsOf(result.value?.rows ?? []));
const importable = computed(() => result.value?.imported === false && counts.value.refused === 0
  && counts.value.created + counts.value.changed > 0);
/** Which of the two buttons shows the running request. */
const isImporting = ref(false);
const { busy, run, close } = useDialogRequest({ messageId: RESULT_ID, close: () => emit('close'),
  refused: () => result.value !== undefined || failure.value !== undefined });
let running: Promise<unknown> | undefined;
onScopeDispose(trackUnsavedChanges(() => false, () => running)); // leaving waits for the answer

watch(file, () => {
  fileErrors.value = [];
  checked.value = result.value = failure.value = undefined;
});

function previewed({ rows }: ProductImportResponse, language: string, headline?: StoredText): Result {
  const { created, changed, refused } = countsOf(rows);
  return { rows, language, imported: false, differing: new Set(), headline: headline
    ?? (refused > 0 ? { key: textKey('web.products.bulk.import.cannot'), args: [{ number: refused }] }
      : { key: created + changed > 0 ? textKey('web.products.bulk.import.notYet') : textKey('web.products.bulk.import.nothingToDo') }) };
}

/** The file as a whole was refused, or could not be checked: nothing was imported. */
function failed(error: ApiError, language: string): void {
  const ofFile = error.fieldErrors.filter(({ field }) => field === FILE_FIELD);
  fileErrors.value = ofFile.map((entry) => serverFieldMessage(entry, language));
  result.value = undefined;
  failure.value = [{ key: textKey('web.products.bulk.import.nothing') },
    ...(ofFile.length > 0 ? [] : [error.detail === '' ? { key: textKey('web.products.bulk.import.unanswered') }
      : { text: error.detail, language }])];
}

/** Handles what the dialog can say something about; an ended session is not. */
async function saying(action: (language: string) => Promise<void>): Promise<void> {
  const language = locale.value;
  try {
    await action(language);
  } catch (error) {
    if (!isApiError(error) || error.code === ErrorCode.UNAUTHENTICATED || error.code === ErrorCode.ABORTED) {
      throw error;
    }
    failed(error, language);
  }
}

async function read(chosen: File): Promise<File | undefined> {
  try {
    return new File([await chosen.arrayBuffer()], chosen.name, { type: chosen.type });
  } catch { // moved, deleted or locked since it was chosen
    fileErrors.value = [{ code: 'UNREADABLE', key: textKey('web.products.bulk.import.unreadable') }];
    return undefined;
  }
}

async function check(): Promise<void> {
  const chosen = file.value;
  fileErrors.value = chosen === null ? [{ code: 'REQUIRED', key: textKey('web.products.bulk.import.fileRequired') }]
    : chosen.size > IMPORT_MAX_BYTES ? [{ code: 'TOO_LARGE', key: textKey('web.products.bulk.import.fileTooLarge'),
      args: [{ number: IMPORT_MAX_MEBIBYTES }] }] : [];
  if (chosen === null || fileErrors.value.length > 0) {
    document.getElementById(FILE_ID)?.focus();
    return;
  }
  await run(() => saying(async (language) => {
    failure.value = undefined;
    checked.value = await read(chosen);
    result.value = checked.value === undefined ? undefined : previewed(await importProducts(checked.value, true), language);
  }));
}

/** What a row does, apart from the id a new product gets by the import. */
const effectOf = ({ action, name, changes, errors, productId }: ImportRow): string => JSON.stringify([action, name, changes,
  errors.map(({ field, code }) => [field, code]), action === 'CREATED' ? null : productId]);

function differingRows(rows: readonly ImportRow[], expected: readonly ImportRow[]): ReadonlySet<number> {
  return new Set(rows.filter((row, index) => effectOf(row) !== effectOf(expected[index] ?? row)).map(({ row }) => row));
}

/** The errors of a refused import, which names rows by their place in the file, at the rows of the preview. */
function refusedRows(error: ApiError, rows: readonly ImportRow[]): readonly ImportRow[] | undefined {
  const byRow = new Map<number, ImportRow['errors']>();
  for (const { field, code, message } of error.fieldErrors) {
    const [, index, column = ''] = ENTRY.exec(field) ?? [];
    if (index !== undefined) {
      byRow.set(Number(index), [...byRow.get(Number(index)) ?? [], { field: column, code, message }]);
    }
  }
  return byRow.size === 0 ? undefined : rows.map((row, index) => ({ ...row, errors: byRow.get(index) ?? [] }));
}

/** Nobody knows whether the file was imported: the table is read again, and the file is compared with the products. */
async function afterLostAnswer(content: File, language: string): Promise<void> {
  emit('imported');
  const now = await importProducts(content, true);
  const { created, changed, refused } = countsOf(now.rows);
  result.value = created + changed + refused === 0
    ? { ...previewed(now, language, { key: textKey('web.products.bulk.import.lostDone') }), imported: true }
    : previewed(now, language, { key: textKey('web.products.bulk.import.lost') });
}

async function send(content: File, preview: Result, language: string): Promise<void> {
  try {
    const { rows } = await importProducts(content, false);
    const differing = differingRows(rows, preview.rows);
    result.value = { rows, differing, language, imported: true, headline: differing.size === 0
      ? { key: textKey('web.products.bulk.import.done') }
      : { key: textKey('web.products.bulk.import.doneDiffering'), args: [{ number: differing.size }] } };
    emit('imported');
  } catch (error) {
    if (isAnswerLost(error)) {
      try {
        await afterLostAnswer(content, language);
      } catch (again) {
        if (!isApiError(again) || again.code === ErrorCode.UNAUTHENTICATED) {
          throw again;
        }
        result.value = undefined;
        failure.value = [{ key: textKey('web.products.bulk.import.lostUnknown') }];
      }
      return;
    }
    const rows = isApiError(error) ? refusedRows(error, preview.rows) : undefined;
    if (rows === undefined) {
      throw error;
    }
    result.value = { ...preview, rows, language, headline: { key: textKey('web.products.bulk.import.refusedNow'),
      args: [{ number: countsOf(rows).refused }] } };
  }
}

async function start(): Promise<void> {
  const [content, preview] = [checked.value, result.value];
  isImporting.value = true;
  await run(() => saying(async (language) => {
    if (content === undefined || preview === undefined) {
      return;
    }
    failure.value = undefined;
    const now = await importProducts(content, true);
    if (differingRows(now.rows, preview.rows).size > 0) {
      result.value = previewed(now, language, { key: textKey('web.products.bulk.import.changedSince') });
      return;
    }
    running = send(content, preview, language);
    try {
      await running;
    } finally {
      running = undefined;
    }
  }));
  isImporting.value = false;
}
</script>

<template>
  <UiDialog open size="large" :title="t('web.products.bulk.import.title')" :close-label="t('web.dialog.close')" @close="close">
    <div v-if="blocked" class="bulk-import">
      <p class="bulk-import__line">{{ t('web.products.bulk.import.blocked') }}</p>
      <div class="bulk-import__actions">
        <UiButton :label="t('web.dialog.close')" @click="close" />
      </div>
    </div>
    <form v-else class="bulk-import" novalidate @submit.prevent="check">
      <template v-if="result?.imported !== true">
        <UiFileField :id="FILE_ID" v-model="file" :label="t('web.products.bulk.import.file')" :accept="IMPORT_ACCEPT"
          :disabled="busy" :hint="t('web.products.bulk.import.hint', [format.number(IMPORT_MAX_MEBIBYTES)])"
          :errors="messages.fieldMessages(fileErrors, TRY_AGAIN)" />
        <p class="bulk-import__line">{{ t('web.products.bulk.import.allOrNothing') }}</p>
      </template>
      <div v-if="failure !== undefined || result !== undefined" :id="RESULT_ID" class="bulk-import__result" tabindex="-1">
        <UiMessage v-if="failure !== undefined">{{ failure.map((reason) => messages.text(reason, TRY_AGAIN)).join(' ') }}</UiMessage>
        <template v-if="result !== undefined">
          <p class="bulk-import__headline">{{ messages.text(result.headline) }}</p>
          <p class="bulk-import__line">
            {{ t('web.products.bulk.import.counts', [format.number(counts.created), format.number(counts.changed),
              format.number(counts.unchanged), format.number(counts.refused)]) }}
          </p>
        </template>
      </div>
      <ImportRows v-if="result !== undefined && result.rows.length > 0" :rows="result.rows" :columns="columns"
        :language="result.language" :differing="result.differing" />
      <div :class="['bulk-import__actions', DIALOG_ACTIONS_CLASS]">
        <UiButton variant="secondary" :label="result?.imported === true ? t('web.dialog.close') : t('web.form.cancel')"
          :disabled="busy" @click="close" />
        <template v-if="result?.imported !== true">
          <UiButton type="submit" :variant="result === undefined ? 'primary' : 'secondary'" :busy="busy && !isImporting" :disabled="busy"
            :label="result === undefined ? t('web.products.bulk.import.check') : t('web.products.bulk.import.checkAgain')" />
          <UiButton v-if="result !== undefined" icon="upload" :label="t('web.products.bulk.import.start')" :busy="isImporting"
            :disabled="busy || !importable" @click="start" />
        </template>
      </div>
    </form>
  </UiDialog>
</template>

<style scoped>
.bulk-import {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.bulk-import__line,
.bulk-import__headline {
  margin: 0;
}

.bulk-import__headline {
  font-weight: 650;
}

.bulk-import__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: var(--app-space-2);
}
</style>
