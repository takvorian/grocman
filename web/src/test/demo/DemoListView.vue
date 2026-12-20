<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { textKey, useText } from '@/shared/i18n';
import {
  booleanFilter, choiceFilter, DataTable, dateRangeFilter, listColumns, pageParams, textFilter, useListView,
} from '@/shared/list';
import { UiButton, UiPageHeader } from '@/shared/ui';
import DemoCreateDialog from './DemoCreateDialog.vue';
import { demoApi, type DemoItem } from './demoServer';

/** A list page as CLAUDE.md describes it ("How to build a list page"), on the test-only demo resource. */
const { t } = useText();
const creating = ref(false);
/** Loaded from the server, like the choices of a real list (key types, units). */
const categories = ref<string[]>([]);
onMounted(async () => {
  categories.value = await demoApi.categories();
});

const columns = listColumns<DemoItem>()([
  { key: 'name', label: textKey('web.demo.name'), value: (item) => item.name, sortField: 'name', hideable: false },
  { key: 'category', label: textKey('web.demo.category'), value: (item) => item.category, sortField: 'category' },
  { key: 'quantity', label: textKey('web.demo.quantity'), type: 'number', value: (item) => item.quantity,
    sortField: 'quantity' },
  { key: 'price', label: textKey('web.demo.price'), type: 'price', value: (item) => item.price, sortField: 'price' },
  { key: 'bestBefore', label: textKey('web.demo.bestBefore'), type: 'date', value: (item) => item.bestBefore,
    sortField: 'bestBefore' },
  { key: 'updatedAt', label: textKey('web.demo.updatedAt'), type: 'dateTime', value: (item) => item.updatedAt,
    hiddenByDefault: true },
  { key: 'active', label: textKey('web.demo.active'), type: 'boolean', value: (item) => item.active },
]);

const list = useListView({
  viewKey: 'demo.items',
  title: textKey('web.demo.title'),
  search: textKey('web.demo.search'),
  columns,
  rowKey: (item) => item.id,
  defaultSort: { field: 'name', direction: 'asc' },
  filters: {
    category: choiceFilter(textKey('web.demo.category'),
      () => categories.value.map((category) => ({ value: category, label: category }))),
    active: booleanFilter(textKey('web.demo.active'),
      { yes: textKey('web.demo.activeYes'), no: textKey('web.demo.activeNo') }),
    bestBefore: dateRangeFilter(textKey('web.demo.bestBefore')),
    note: textFilter(textKey('web.demo.note')),
  },
  load: (query, signal) => demoApi.list({
    ...pageParams(query),
    q: query.search || undefined,
    category: query.filters.category || undefined,
    active: query.filters.active ?? undefined,
    from: query.filters.bestBefore.from || undefined,
    to: query.filters.bestBefore.to || undefined,
    note: query.filters.note || undefined,
  }, signal),
});
</script>

<template>
  <UiPageHeader :title="t('web.demo.title')">
    <template #actions>
      <UiButton icon="add" :label="t('web.demo.new')" @click="creating = true" />
    </template>
  </UiPageHeader>
  <DataTable :list="list">
    <template #cell-name="{ row, text }">
      <RouterLink :to="{ name: 'demoEdit', params: { id: row.id } }">{{ text }}</RouterLink>
    </template>
  </DataTable>
  <DemoCreateDialog :open="creating" @close="creating = false" @created="creating = false; list.reload()" />
</template>
