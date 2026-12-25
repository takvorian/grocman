<script setup lang="ts">
import { textKey, useText } from '@/shared/i18n';
import { pageLocally, useListView } from '@/shared/list';
import {
  asListColumns, ColumnSets, EditableTable, GridProblems, SetFieldBar, useEditableTable, useGridEdits,
} from '@/shared/list/grid';
import { UiPageHeader } from '@/shared/ui';
import { DEMO_COLUMNS, DEMO_RULES, demoAnswers, demoRows, demoTable, type DemoRow } from './demoGrid';

/** An editable table as `@/shared/list/grid` describes it, on rows of the test. */
const { t } = useText();
const columns = asListColumns(DEMO_COLUMNS);
const list = useListView<DemoRow, Record<string, never>, 'name'>({
  viewKey: 'demo.grid',
  title: textKey('web.demo.title'),
  search: textKey('web.demo.search'),
  columns,
  rowKey: (row) => row.id,
  pageSizes: [5, 50],
  load: async (query) => {
    await demoAnswers.gate;
    return pageLocally(demoRows.value, query, { columns, matches: (row, search) => row.name.includes(search) });
  },
});
const rowKey = ({ id }: DemoRow): number => id;
const edits = useGridEdits<DemoRow>({
  columns: DEMO_COLUMNS, rowKey, versionOf: ({ version }) => version, rules: () => DEMO_RULES, valuesOf: () => undefined,
});
const grid = useEditableTable({ list, columns: DEMO_COLUMNS, edits, rowKey, rowName: ({ row }) => row.name,
  locked: () => false });
const PROBLEMS_ID = 'demo-problems';
const sets = [{ key: 'short', label: textKey('web.demo.edit'), columns: ['quantity'] }];
demoTable.edits = edits; // the test saves through it
</script>

<template>
  <UiPageHeader :title="t('web.demo.title')" />
  <GridProblems v-if="edits.withInput.value.length > 0" :grid="grid" :heading-id="PROBLEMS_ID">
    {{ t('web.demo.edit') }}
  </GridProblems>
  <EditableTable :grid="grid">
    <template #tools><ColumnSets :list="list" :sets="sets" /></template>
    <template #above><SetFieldBar :grid="grid" /></template>
  </EditableTable>
</template>
