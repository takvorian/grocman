<script setup lang="ts">
import { onMounted, shallowRef } from 'vue';
import { api, call, isApiError, type LanguageDetailsResponse, type LanguageProgressResponse } from '@/api';
import { useLanguageStore } from '@/app/stores/language';
import { useDeletion } from '@/shared/composables/deletion';
import { TRY_AGAIN, useStoredMessages, type StoredArgument, type StoredText } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import { UiBadge, UiButton, UiMessage, UiPageHeader, UiProgress, type MenuEntry } from '@/shared/ui';
import LanguageDialog from './LanguageDialog.vue';
import TextsSubNav from './TextsSubNav.vue';
import { FALLBACK, languageProgress } from './textsApi';

/**
 * W25.3: the languages with code, name, active, default and translation progress; add, change (name, active, default
 * language) and delete. What the server always refuses is not offered (W25.1): no "delete" for a shipped language
 * (marked as such; English among them) and the default language, no "make default" for an inactive language; what it
 * refuses otherwise (a change meanwhile) is shown with its reason. After every change the language switcher and the
 * texts follow (language store `refresh`, W25.5).
 */
const { t, locale } = useText();
const messages = useStoredMessages();
const format = useFormat();
const languageStore = useLanguageStore();
const deletion = useDeletion();
const progress = shallowRef(new Map<string, LanguageProgressResponse>());
/** Open dialog: `null` = add, a language = change it, `undefined` = closed. */
const dialog = shallowRef<LanguageDetailsResponse | null>();
const refusal = shallowRef<StoredText>();
const UNPROCESSABLE_OR_CONFLICT = [409, 422];

async function loadProgress(): Promise<void> {
  progress.value = new Map((await languageProgress()).map((entry) => [entry.code, entry]));
}

const columns = listColumns<LanguageDetailsResponse>()([
  { key: 'code', label: textKey('web.languages.code'), value: (language) => language.code, sortField: 'code',
    hideable: false },
  { key: 'name', label: textKey('web.languages.name'), value: (language) => language.name, sortField: 'name' },
  { key: 'active', label: textKey('web.languages.active'), type: 'boolean', value: (language) => language.active },
  { key: 'defaultLanguage', label: textKey('web.languages.defaultLanguage'), type: 'boolean',
    value: (language) => language.defaultLanguage },
  { key: 'progress', label: textKey('web.languages.progress'), type: 'number',
    value: (language) => progress.value.get(language.code)?.percent },
]);

async function changed(): Promise<void> {
  await Promise.all([list.reload(), loadProgress(), languageStore.refresh()]);
}

async function makeDefault(language: LanguageDetailsResponse): Promise<void> {
  refusal.value = undefined;
  const pageLanguage = locale.value; // of the server's message in the answer
  try {
    await call(api.updateLanguage({ path: { code: language.code }, body: { name: language.name, active: language.active,
      defaultLanguage: true, version: language.version } }));
  } catch (error) {
    if (!isApiError(error) || !UNPROCESSABLE_OR_CONFLICT.includes(error.status)) {
      throw error;
    }
    refusal.value = { text: error.detail, language: pageLanguage };
  }
  await changed();
}

/** W25.3: deleting a language deletes its translations too; the question says so, with their number if known. */
function deleteQuestion(language: LanguageDetailsResponse): { message: TextKey; args: StoredArgument[] } {
  const translated = progress.value.get(language.code)?.translated;
  if (translated === undefined) {
    return { message: textKey('web.languages.deleteMessageUncounted'), args: [language.name] };
  }
  return translated === 1 ? { message: textKey('web.languages.deleteMessageOne'), args: [language.name] }
    : { message: textKey('web.languages.deleteMessage'), args: [language.name, { number: translated }] };
}

function actions(language: LanguageDetailsResponse): MenuEntry[] {
  return [
    { kind: 'action', id: 'edit', label: t('web.languages.editAction'), icon: 'edit',
      select: () => {
        dialog.value = language;
      } },
    ...(language.defaultLanguage || !language.active ? [] : [{ kind: 'action' as const, id: 'default',
      label: t('web.languages.makeDefault'), icon: 'check' as const, select: () => void makeDefault(language) }]),
    ...(language.shipped || language.defaultLanguage ? [] : [{ kind: 'action' as const, id: 'delete',
      label: t('web.languages.delete'), icon: 'delete' as const,
      select: () => void deletion.remove({ name: language.name, version: language.version,
        question: deleteQuestion(language),
        send: (headers) => call(api.deleteLanguage({ path: { code: language.code }, headers })),
        done: changed, refresh: changed }) }]),
  ];
}

const list = useListView({
  viewKey: 'texts.languages',
  title: textKey('web.languages.title'),
  columns,
  rowKey: (language) => language.code,
  defaultSort: { field: 'code', direction: 'asc' },
  rowActions: actions,
  load: async (query, signal) => call(api.maintainedLanguages({ query: pageParams(query), signal,
    headers: listHeaders(query) })),
});

onMounted(loadProgress);

async function saved(): Promise<void> {
  dialog.value = undefined;
  await changed();
}
</script>

<template>
  <UiPageHeader :title="t('web.languages.title')">
    <template #actions>
      <UiButton icon="add" :label="t('web.languages.add')" @click="dialog = null" />
    </template>
  </UiPageHeader>
  <TextsSubNav />
  <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
    @dismiss="deletion.dismiss()">
    {{ deletion.message.value }}
  </UiMessage>
  <UiMessage v-if="refusal !== undefined" :dismiss-label="t('web.list.dismiss')" @dismiss="refusal = undefined">
    {{ messages.text(refusal, TRY_AGAIN) }}
  </UiMessage>
  <DataTable :list="list">
    <template #cell-code="{ row, text }">
      <span class="languages__code">
        <span :lang="row.code">{{ text }}</span>
        <UiBadge v-if="row.code === FALLBACK" tone="neutral">{{ t('web.languages.fallback') }}</UiBadge>
        <UiBadge v-if="row.shipped" tone="neutral">{{ t('web.languages.shippedBadge') }}</UiBadge>
        <UiBadge v-if="row.defaultLanguage" tone="accent">{{ t('web.languages.defaultBadge') }}</UiBadge>
        <UiBadge v-if="!row.active" tone="muted">{{ t('web.languages.inactiveBadge') }}</UiBadge>
      </span>
    </template>
    <template #cell-progress="{ row, value }">
      <UiProgress v-if="typeof value === 'number'" :value="value"
        :label="t('web.languages.progressOf', [row.name])" :text="t('web.languages.percent', [format.number(value)])" />
    </template>
  </DataTable>
  <LanguageDialog :open="dialog !== undefined" :language="dialog ?? undefined" @close="dialog = undefined"
    @saved="saved" />
</template>

<style scoped>
.languages__code {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2);
}
</style>
