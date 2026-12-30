<script setup lang="ts">
import { ref } from 'vue';
import { useRoute } from 'vue-router';
import { textKey, useText } from '@/shared/i18n';
import {
  choiceFilter, DataTable, listColumns, listHeaders, multiChoiceFilter, pageParams, useListView,
} from '@/shared/list';
import { CATEGORIES, demoApi, type DemoItem } from './demoServer';

/**
 * Test support only: a list with everything a list may have besides (W03): amounts that unfold below their item, marks,
 * buttons in the rows, two arrangements, a filter that stands open, one that needs a permission, and a sum below the rows.
 */
interface Line {
  key: string;
  name: string;
  quantity: number;
  item: DemoItem;
  isAmount: boolean;
}

const { t } = useText();
const route = useRoute();
const pressed = ref('');

const list = useListView({
  viewKey: 'demo.nested',
  title: textKey('web.demo.title'),
  columns: listColumns<Line>()([
    { key: 'name', label: textKey('web.demo.name'), value: ({ name }) => name, sortField: 'name', hideable: false },
    { key: 'quantity', label: textKey('web.demo.quantity'), type: 'number', value: ({ quantity }) => quantity,
      sortField: 'quantity' },
  ]),
  rowKey: ({ key }) => key,
  defaultSort: { field: 'name', direction: 'asc' },
  subRows: ({ item, isAmount }) => (isAmount ? [] : item.lines.map(({ amount }, index) => (
    { key: `${item.id}/${index}`, name: `${item.name} no. ${index + 1}`, quantity: amount, item, isAmount: true }))),
  canMark: () => route.query.marks !== 'off',
  rowButtons: ({ name }) => [
    { kind: 'action', id: 'edit', label: t('web.demo.edit'), icon: 'edit', select: () => { pressed.value = name; } }],
  arrangements: { label: textKey('web.demo.storeOrder'), options: [
    { value: 'a', label: textKey('web.demo.storeOrder') }, { value: 'b', label: textKey('web.demo.otherStore') }] },
  filters: {
    category: { ...choiceFilter(textKey('web.demo.category'), () => CATEGORIES.map((name) => ({ value: name, label: name }))),
      offered: () => route.query.category !== 'off' },
    categories: multiChoiceFilter(textKey('web.demo.categories'),
      () => CATEGORIES.map((name) => ({ value: name, label: name })), { open: true }),
  },
  async load(query, signal) {
    const page = await demoApi.list({ ...pageParams(query), group: query.arrangement,
      category: query.filters.category || undefined,
      categories: query.filters.categories.length === 0 ? undefined : [...query.filters.categories] },
    signal, listHeaders(query));
    return { ...page, content: page.content.map((item) => (
      { key: String(item.id), name: item.name, quantity: item.quantity, item, isAmount: false })) };
  },
});
const names = (rows: readonly Line[]): string => rows.map(({ name }) => name).join('; ');
</script>

<template>
  <DataTable :list="list">
    <template #marks="{ rows }"><output data-testid="marked">{{ names(rows) }}</output></template>
    <template #summary><span data-testid="summary">{{ list.total.value }}</span></template>
  </DataTable>
  <output data-testid="pressed">{{ pressed }}</output>
</template>
