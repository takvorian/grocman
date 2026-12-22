<script setup lang="ts">
import { computed, onMounted, reactive, ref, shallowRef, watch } from 'vue';
import {
  api, call, ErrorCode, isApiError, type LanguageDetailsResponse, type TextAreaResponse, type TextKeyResponse,
  type TextResponse,
} from '@/api';
import { confirm } from '@/shared/composables/confirmation';
import { TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import {
  choiceFilter, DataTable, listHeaders, pageParams, useListView, type ListColumn,
} from '@/shared/list';
import { UiButton, UiMessage } from '@/shared/ui';
import TextCell from './TextCell.vue';
import { currentText, FALLBACK, resetText, saveText, textAreas } from './textsApi';
import { referencePlaceholders, textValidators } from './textRules';
import { useInlineEditing } from './useInlineEditing';

/**
 * W25.1, W25.2: the table text key × languages. One column per language; which languages are shown is the user's
 * column choice (remembered with the list, Q-UX-2), English is always shown – it is the fallback a missing text shows
 * and the reference of the placeholders (Q-I18N-5). Filters as the API offers them: search over key and the shown
 * texts, surface (scope), area (second key segment; the server names those that exist, here only the ones of the
 * chosen surface), and the two switches "only
 * missing" and "only changed" in a shown language (each a choice of one option, so that it is sent as `true` or not at
 * all: a yes/no filter would offer "no", which the API cannot express).
 *
 * Cells are edited in place and saved one at a time (useInlineEditing). Edits stay open while the user pages, filters
 * or sorts; edits of cells not on the page are listed above the table with "save" and "discard".
 */
const props = defineProps<{ languages: readonly LanguageDetailsResponse[] }>();
const emit = defineEmits<{ changed: [] }>();
const { t, locale } = useText();
const messages = useStoredMessages();

const SCOPES = ['web', 'android', 'server', 'common'] as const;
type Scope = (typeof SCOPES)[number];
const SCOPE_LABELS = {
  web: textKey('web.texts.scopeWeb'), android: textKey('web.texts.scopeAndroid'),
  server: textKey('web.texts.scopeServer'), common: textKey('web.texts.scopeCommon'),
} as const satisfies Record<Scope, unknown>;
/** The one option of an "only …" switch. */
const ONLY = 'only';
const COLUMN_PREFIX = 'text-';
/** Answers to a reset shown at the cell: invalid, gone, changed meanwhile, refused. */
const REFUSALS = [400, 404, 409, 422];
/** Separates key and language in a cell id (neither contains it). */
const CELL_SEPARATOR = '|';

/** The DataTable slot of a language column. */
function cellSlot(language: string): `cell-${string}` {
  return `cell-${COLUMN_PREFIX}${language}`;
}

function cellId(key: string, language: string): string {
  return `${key}${CELL_SEPARATOR}${language}`;
}

/** An element id from a key (letters, digits, dots, underscores) and a language code. */
function domId(key: string, language: string): string {
  return `text-cell-${key.replace(/[^A-Za-z0-9_-]/g, '-')}-${language}`;
}

const nameOf = (code: string) => props.languages.find((language) => language.code === code)?.name ?? code;

/** Saved or reset cells until the list has loaded again: the new state shows at once. */
const overlay = reactive(new Map<string, TextResponse>());
/** Why a reset failed, per cell. */
const cellMessages = reactive(new Map<string, StoredText>());

function entryOf(row: TextKeyResponse, language: string): TextResponse {
  return overlay.get(cellId(row.key, language)) ?? row.texts.find((entry) => entry.language === language)
    ?? { key: row.key, language, status: 'MISSING' };
}

function englishOf(key: string, row?: TextKeyResponse): TextResponse | undefined {
  return overlay.get(cellId(key, FALLBACK)) ?? row?.texts.find((entry) => entry.language === FALLBACK);
}

const languageColumns = computed(() => [...props.languages].sort((left, right) =>
  Number(right.code === FALLBACK) - Number(left.code === FALLBACK) || left.code.localeCompare(right.code)));

const columns = computed((): ListColumn<TextKeyResponse, 'key'>[] => [
  { key: 'key', label: textKey('web.texts.key'), value: (row) => row.key, sortField: 'key', hideable: false },
  ...languageColumns.value.map((language): ListColumn<TextKeyResponse, 'key'> => ({
    key: `${COLUMN_PREFIX}${language.code}`,
    label: textKey('web.texts.languageColumn'),
    labelArgs: [language.name, language.code],
    value: (row) => entryOf(row, language.code).text,
    hideable: language.code !== FALLBACK,
  })),
]);

/** The languages of the visible columns (filled once the list exists), sent as `language`. */
const shownLanguages = ref<string[]>([]);

/** The areas of every surface; empty until loaded (a remembered area is kept meanwhile). */
const areas = shallowRef<readonly TextAreaResponse[]>([]);
/** The chosen surface (filled once the list exists): it narrows the areas. */
const chosenScope = ref('');
const areaOptions = computed(() => [...new Set(areas.value
  .filter((entry) => chosenScope.value === '' || entry.scope === chosenScope.value).map((entry) => entry.area))]
  .sort().map((area) => ({ value: area, label: area })));

onMounted(async () => {
  areas.value = await textAreas();
});

const list = useListView({
  viewKey: 'texts.table',
  title: textKey('web.texts.tableTitle'),
  search: textKey('web.texts.search'),
  columns,
  rowKey: (row) => row.key,
  defaultSort: { field: 'key', direction: 'asc' },
  filters: {
    scope: choiceFilter(textKey('web.texts.surface'), () => SCOPES.map((scope) => ({ value: scope,
      label: t(SCOPE_LABELS[scope]) }))),
    area: choiceFilter(textKey('web.texts.area'), () => areaOptions.value),
    missing: choiceFilter(textKey('web.texts.missingFilter'), () => [{ value: ONLY, label: t('web.texts.onlyMissing') }]),
    modified: choiceFilter(textKey('web.texts.modifiedFilter'),
      () => [{ value: ONLY, label: t('web.texts.onlyModified') }]),
  },
  context: () => ({ languages: shownLanguages.value }),
  load: (query, signal) => call(api.listTexts({
    query: {
      ...pageParams(query),
      search: query.search || undefined,
      scope: (query.filters.scope || undefined) as Scope | undefined,
      area: query.filters.area || undefined,
      language: query.context.languages.length === 0 ? undefined : [...query.context.languages],
      missing: query.filters.missing === ONLY || undefined,
      modified: query.filters.modified === ONLY || undefined,
    },
    signal,
    headers: listHeaders(query),
  })),
});

watch(() => list.visibleColumns.value.filter((column) => column.key.startsWith(COLUMN_PREFIX))
  .map((column) => column.key.substring(COLUMN_PREFIX.length)), (codes) => {
  if (codes.join() !== shownLanguages.value.join()) {
    shownLanguages.value = codes;
  }
}, { immediate: true });

watch(() => list.filters.scope, (scope) => {
  chosenScope.value = scope;
}, { immediate: true });

// The rows were loaded again: they are the current state.
watch(list.rows, () => overlay.clear());

/** The English entries of every key seen: the reference of an edit whose row is no longer on the page. */
const references = new Map<string, TextResponse>();
watch(list.rows, (rows) => rows.forEach((row) => {
  const english = englishOf(row.key, row);
  if (english !== undefined) {
    references.set(row.key, english);
  }
}));

function englishFor(key: string): TextResponse | undefined {
  return englishOf(key, list.rows.value.find((row) => row.key === key)) ?? references.get(key);
}

const editing = useInlineEditing<TextResponse, TextResponse>({
  rules: (entry) => textValidators(referencePlaceholders(englishFor(entry.key))),
  send: saveText,
  current: (entry) => currentText(entry.key, entry.language),
  adopt: (_entry, saved) => saved,
});

const shownCells = computed(() => new Set(list.rows.value.flatMap((row) =>
  shownLanguages.value.map((language) => cellId(row.key, language)))));
/** Open edits of cells not on this page (another page, filtered out, column hidden). */
const pendingElsewhere = computed(() => [...editing.edits.entries()].filter(([id]) => !shownCells.value.has(id)));

function changed(entry: TextResponse): void {
  overlay.set(cellId(entry.key, entry.language), entry);
  emit('changed');
  void list.reload();
}

async function savePending(id: string): Promise<void> {
  const saved = await editing.save(id);
  if (saved !== undefined) {
    changed(saved);
  }
}

async function reset(entry: TextResponse): Promise<void> {
  const id = cellId(entry.key, entry.language);
  const withDefault = entry.defaultText !== undefined;
  const confirmed = await confirm({
    title: textKey('web.texts.resetTitle'),
    message: withDefault ? textKey('web.texts.resetMessage') : textKey('web.texts.resetRemoveMessage'),
    args: withDefault ? [entry.key, nameOf(entry.language), entry.defaultText ?? ''] : [entry.key, nameOf(entry.language)],
    confirm: textKey('web.texts.resetConfirm'),
    cancel: textKey('web.confirm.cancel'),
  });
  if (!confirmed || entry.version === undefined) {
    return;
  }
  cellMessages.delete(id);
  const language = locale.value; // of the server's message in the answer
  try {
    changed(await resetText(entry, entry.version));
  } catch (error) {
    if (!isApiError(error) || !REFUSALS.includes(error.status)) {
      throw error;
    }
    cellMessages.set(id, error.code === ErrorCode.CONCURRENT_MODIFICATION
      ? { key: textKey('web.texts.resetConflict') } : { text: error.detail, language });
    await list.reload();
  }
}

/** A key in parts that end after each dot: the key column breaks there, not inside a word (`<wbr>`). */
function keyParts(key: string): string[] {
  return key.split(/(?<=\.)/);
}

/** Why a reset of the cell failed, in the language of the page now. */
function cellMessage(id: string): string | undefined {
  const message = cellMessages.get(id);
  return message === undefined ? undefined : messages.text(message, TRY_AGAIN);
}

function pendingLabel(id: string): string {
  const [key = '', language = ''] = id.split(CELL_SEPARATOR);
  return t('web.texts.pendingCell', [key, nameOf(language)]);
}

defineExpose({ reload: () => list.reload() });
</script>

<template>
  <section v-if="pendingElsewhere.length > 0" class="text-table__pending" :aria-label="t('web.texts.pendingTitle')">
    <UiMessage tone="info">
      <span class="text-table__pending-body">
        <span>{{ t('web.texts.pendingTitle') }}</span>
        <ul class="text-table__pending-list">
          <li v-for="[id, edit] in pendingElsewhere" :key="id">
            <span class="text-table__pending-name">{{ pendingLabel(id) }}</span>
            <span class="text-table__pending-draft">{{ edit.draft }}</span>
            <span v-for="(problem, index) in messages.fieldMessages(edit.errors)" :key="index" class="text-table__pending-error">
              {{ problem.message }}
            </span>
            <span v-if="edit.conflict !== undefined" class="text-table__pending-error">
              {{ t('web.texts.pendingConflict') }}
            </span>
            <span class="text-table__pending-actions">
              <UiButton variant="secondary" :label="t('web.texts.pendingSave', [pendingLabel(id)])" :busy="edit.busy"
                :disabled="edit.conflict !== undefined" @click="savePending(id)" />
              <UiButton variant="quiet" :label="t('web.texts.pendingDiscard', [pendingLabel(id)])"
                @click="editing.cancel(id)" />
            </span>
          </li>
        </ul>
      </span>
    </UiMessage>
  </section>
  <DataTable :list="list">
    <template #cell-key="{ text }">
      <code class="text-table__key"><template v-for="(part, index) in keyParts(text)" :key="index"><wbr
        v-if="index > 0">{{ part }}</template></code>
    </template>
    <template v-for="language in languageColumns" :key="language.code" #[cellSlot(language.code)]="{ row }">
      <TextCell
        :cell-id="cellId(row.key, language.code)"
        :dom-id="domId(row.key, language.code)"
        :entry="entryOf(row, language.code)"
        :english="englishFor(row.key)"
        :language-name="language.name"
        :editing="editing"
        :message="cellMessage(cellId(row.key, language.code))"
        @saved="changed"
        @reset="reset"
        @dismiss="cellMessages.delete(cellId(row.key, language.code))"
      />
    </template>
  </DataTable>
</template>

<style scoped>
.text-table__key {
  font-size: 0.8125rem;
  /* Breaks after the dots (<wbr>); inside a segment only when that alone is wider than the column. */
  overflow-wrap: break-word;
}

.text-table__pending {
  margin-bottom: var(--app-space-4);
}

.text-table__pending-body {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.text-table__pending-list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  margin: 0;
  padding: 0;
  list-style: none;
}

.text-table__pending-list li {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2);
}

.text-table__pending-name {
  font-weight: 600;
  overflow-wrap: anywhere;
}

.text-table__pending-draft {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.text-table__pending-error {
  color: var(--app-error);
}

.text-table__pending-actions {
  display: inline-flex;
  gap: var(--app-space-2);
}
</style>
