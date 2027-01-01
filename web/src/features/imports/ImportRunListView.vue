<script setup lang="ts">
import { api, call, type ImportRunSummaryResponse } from '@/api';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import { UiPageHeader } from '@/shared/ui';
import { ImportRoute } from './routeNames';
import { scopeText } from './runTexts';

/** FM-IMP-5, W26.4: every run of an import, the newest first; its start leads to its log. Nothing is ever deleted here. */
const { t } = useText();

const list = useListView({
  viewKey: 'imports.runs',
  title: textKey('web.import.runs.title'),
  columns: listColumns<ImportRunSummaryResponse>()([
    { key: 'startedAt', label: textKey('web.import.runs.startedAt'), type: 'dateTime', sortField: 'startedAt',
      hideable: false, value: ({ startedAt }) => startedAt },
    { key: 'startedBy', label: textKey('web.import.runs.startedBy'), value: ({ startedBy }) => startedBy?.name },
    { key: 'status', label: textKey('web.import.runs.status'),
      value: ({ status }) => t(enumKey('ImportRunStatus', status)) },
    { key: 'warnings', label: textKey('web.import.runs.warnings'), type: 'number', value: ({ warnings }) => warnings },
    { key: 'errors', label: textKey('web.import.runs.errors'), type: 'number', value: ({ errors }) => errors },
    { key: 'source', label: textKey('web.import.runs.source'), value: ({ source }) => t(enumKey('ImportSource', source)) },
    { key: 'sourceAddress', label: textKey('web.import.runs.address'), value: ({ sourceAddress }) => sourceAddress,
      width: { min: 10, max: 22 } },
    { key: 'scope', label: textKey('web.import.scope.label'), value: ({ scope }) => scopeText(scope, t),
      width: { min: 8, max: 18 } },
    { key: 'behaviour', label: textKey('web.import.behaviour.label'),
      value: ({ behaviour }) => t(enumKey('ImportBehaviour', behaviour)), width: { min: 8, max: 18 } },
  ]),
  rowKey: ({ id }) => id,
  defaultSort: { field: 'startedAt', direction: 'desc' },
  load: (query, signal) => call(api.listImportRuns({ query: pageParams(query), signal, headers: listHeaders(query) })),
});
</script>

<template>
  <UiPageHeader :title="t('web.import.runs.title')" />
  <p>
    <RouterLink :to="{ name: ImportRoute.IMPORT }">{{ t('web.import.runs.toImport') }}</RouterLink>
  </p>
  <DataTable :list="list">
    <template #cell-startedAt="{ row, text }">
      <RouterLink :to="{ name: ImportRoute.RUN, params: { id: row.id } }">{{ text }}</RouterLink>
    </template>
  </DataTable>
</template>
