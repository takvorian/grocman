<script setup lang="ts">
import { api, call, type ImportMessageResponse } from '@/api';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { IMPORT_ENTITIES, IMPORT_MESSAGE_LEVELS } from '@/shared/i18n/dynamicKeys';
import { choiceFilter, DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import { recordOf } from './hintGroups';

/**
 * W26.4, FM-IMP-5: the messages of one run, in the order in which it wrote them (`id`). The server writes their texts, so they are
 * read again after a language switch. The text stands right behind the level, which stays in view: on a narrow screen it is read
 * without scrolling. The filters belong to this run: the next one opens with all its messages.
 */
const props = defineProps<{ runId: number }>();
const { t, locale } = useText();
type Level = ImportMessageResponse['level'];
type Entity = NonNullable<ImportMessageResponse['entity']>;

const list = useListView({
  viewKey: 'imports.messages',
  title: textKey('web.import.messages.title'),
  columns: listColumns<ImportMessageResponse>()([
    { key: 'level', label: textKey('web.import.messages.level'), hideable: false,
      value: ({ level }) => t(enumKey('ImportMessageLevel', level)) },
    { key: 'text', label: textKey('web.import.messages.text'), value: ({ text }) => text, width: { min: 14, max: 44 } },
    { key: 'entity', label: textKey('web.import.count.entity'),
      value: ({ entity }) => (entity === undefined ? undefined : t(enumKey('ImportEntity', entity))) },
    { key: 'record', label: textKey('web.import.messages.record'), value: recordOf, width: { min: 8, max: 18 } },
  ]),
  rowKey: ({ id }) => id,
  defaultSort: { field: 'id', direction: 'asc' },
  rememberFilters: false,
  filters: {
    level: choiceFilter(textKey('web.import.messages.level'), () => IMPORT_MESSAGE_LEVELS
      .map((value) => ({ value, label: t(enumKey('ImportMessageLevel', value)) }))),
    entity: choiceFilter(textKey('web.import.count.entity'), () => IMPORT_ENTITIES
      .map((value) => ({ value, label: t(enumKey('ImportEntity', value)) }))),
  },
  context: () => ({ language: locale.value }),
  load: (query, signal) => call(api.listImportRunMessages({
    path: { id: props.runId },
    query: { ...pageParams(query), level: (query.filters.level || undefined) as Level | undefined,
      entity: (query.filters.entity || undefined) as Entity | undefined },
    signal, headers: listHeaders(query),
  })),
});
</script>

<template>
  <section class="run-messages" aria-labelledby="run-messages">
    <h3 id="run-messages" class="run-messages__title">{{ t('web.import.messages.title') }}</h3>
    <DataTable :list="list" />
  </section>
</template>

<style scoped>
.run-messages {
  min-width: 0;
}

.run-messages__title {
  margin: 0 0 var(--app-space-2);
  font-size: 1.125rem;
}
</style>
