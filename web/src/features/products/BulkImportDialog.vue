<script setup lang="ts">
import { computed, onScopeDispose, ref, shallowRef, watch } from 'vue';
import { ErrorCode, isApiError, type ApiError, type ProductImportResponse } from '@/api';
import { showPageNotice, type NoticeKind } from '@/shared/composables/pageNotices';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import {
  leaveRequestCount, serverFieldMessage, trackUnsavedChanges, TRY_AGAIN, useDialogRequest, useStoredMessages, type StoredFieldMessage,
  type StoredText,
} from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText, type TextKey } from '@/shared/i18n';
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
 * From "Import" to its answer everything is one running save: leaving waits for it, and a user who has left by then
 * reads in the notice area how it ended. The check alone changes nothing: closing the dialog aborts it.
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

/** What the field holds: only until it is checked, or the browser would not take the same file, corrected, again. */
const file = ref<File | null>(null);
const chosen = shallowRef<File>();
const fileErrors = shallowRef<readonly StoredFieldMessage[]>([]);
/** The bytes that were checked: the same are imported, whatever happens to the file on the disk. */
const checked = shallowRef<File>();
const result = shallowRef<Result>();
/** Why there is no result. */
const failure = shallowRef<readonly StoredText[]>();
const counts = computed(() => countsOf(result.value?.rows ?? []));
const importable = computed(() => result.value?.imported === false && counts.value.refused === 0
  && counts.value.created + counts.value.changed > 0);
const REQUEST = { messageId: RESULT_ID, close: () => emit('close'),
  refused: () => result.value !== undefined || failure.value !== undefined };
const checking = useDialogRequest({ ...REQUEST, abortable: true });
const importing = useDialogRequest(REQUEST);
const busy = computed(() => checking.busy.value || importing.busy.value);
/** The check still running is aborted with the dialog; an import is not. */
const close = (): void => (importing.busy.value ? importing.close() : checking.close());

type Ending = 'done' | 'differing' | 'nothing' | 'unknown';
/** How an import ended, for a page the user has left. */
const LEFT: Record<Ending, { key: TextKey; kind: NoticeKind }> = {
  done: { key: textKey('web.products.bulk.import.left.done'), kind: 'information' },
  differing: { key: textKey('web.products.bulk.import.left.differing'), kind: 'information' },
  nothing: { key: textKey('web.products.bulk.import.left.nothing'), kind: 'failure' },
  unknown: { key: textKey('web.products.bulk.import.left.unknown'), kind: 'failure' },
};
const ending = ref<Ending>('nothing');
let running: Promise<unknown> | undefined;
onScopeDispose(trackUnsavedChanges(() => false, () => running)); // leaving waits for the answer

watch(file, (now) => {
  if (now === null) {
    return; // emptied by the check
  }
  chosen.value = now;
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

/** From the disk each time; browsers refuse a file that was changed since it was chosen, which must be chosen anew. */
async function read(from: File): Promise<File | undefined> {
  try {
    return new File([await from.arrayBuffer()], from.name, { type: from.type });
  } catch {
    chosen.value = undefined;
    fileErrors.value = [{ code: 'UNREADABLE', key: textKey('web.products.bulk.import.unreadable') }];
    return undefined;
  }
}

async function check(): Promise<void> {
  const from = chosen.value;
  fileErrors.value = from === undefined ? [{ code: 'REQUIRED', key: textKey('web.products.bulk.import.fileRequired') }]
    : from.size > IMPORT_MAX_BYTES ? [{ code: 'TOO_LARGE', key: textKey('web.products.bulk.import.fileTooLarge'),
      args: [{ number: IMPORT_MAX_MEBIBYTES }] }] : [];
  if (from === undefined || fileErrors.value.length > 0) {
    document.getElementById(FILE_ID)?.focus();
    return;
  }
  await checking.run((signal) => saying(async (language) => {
    failure.value = undefined;
    try {
      checked.value = await read(from);
      result.value = checked.value === undefined ? undefined
        : previewed(await importProducts(checked.value, true, signal), language);
    } finally {
      file.value = null;
    }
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
  ending.value = 'unknown';
  emit('imported');
  const now = await importProducts(content, true);
  const { created, changed, refused } = countsOf(now.rows);
  if (created + changed + refused === 0) {
    ending.value = 'done';
  }
  result.value = created + changed + refused === 0
    ? { ...previewed(now, language, { key: textKey('web.products.bulk.import.lostDone') }), imported: true }
    : previewed(now, language, { key: textKey('web.products.bulk.import.lost') });
}

async function send(content: File, preview: Result, language: string): Promise<void> {
  try {
    const { rows } = await importProducts(content, false);
    const differing = differingRows(rows, preview.rows);
    ending.value = differing.size === 0 ? 'done' : 'differing';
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

async function importChecked(): Promise<void> {
  const [content, preview] = [checked.value, result.value];
  await importing.run(() => saying(async (language) => {
    if (content === undefined || preview === undefined) {
      return;
    }
    failure.value = undefined;
    const now = await importProducts(content, true);
    if (differingRows(now.rows, preview.rows).size > 0) {
      result.value = previewed(now, language, { key: textKey('web.products.bulk.import.changedSince') });
      return;
    }
    await send(content, preview, language);
  }));
}

async function start(): Promise<void> {
  const leaveRequests = leaveRequestCount();
  ending.value = 'nothing';
  running = importChecked();
  try {
    await running;
  } finally {
    running = undefined;
  }
  if (leaveRequestCount() !== leaveRequests) {
    const differing = result.value?.differing.size ?? 0;
    const { key, kind } = LEFT[ending.value];
    showPageNotice({ key, args: differing === 0 ? [] : [{ number: differing }] }, kind);
  }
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
        <p v-if="file === null && chosen !== undefined" class="bulk-import__line">{{ t('web.products.bulk.import.chosen', [chosen.name]) }}</p>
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
          :disabled="importing.busy.value" @click="close" />
        <template v-if="result?.imported !== true">
          <UiButton type="submit" :variant="result === undefined ? 'primary' : 'secondary'" :busy="checking.busy.value" :disabled="busy"
            :label="result === undefined ? t('web.products.bulk.import.check') : t('web.products.bulk.import.checkAgain')" />
          <UiButton v-if="result !== undefined" icon="upload" :label="t('web.products.bulk.import.start')" :busy="importing.busy.value"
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
