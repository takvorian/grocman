<script setup lang="ts">
import { useRoute } from 'vue-router';
import { textKey, useText } from '@/shared/i18n';
import { choiceFilter, DataTable, isRecordId, listColumns, listHeaders, pageParams, recordFilter, useListView } from '@/shared/list';
import { CATEGORIES, demoApi, type DemoItem } from './demoServer';

/**
 * Test support only: a list whose server does more of the work (W21): the file of the export, the rows below a row read when it
 * unfolds, a filter by one record found by typing, and filters the address presets.
 */
interface Line {
  key: string;
  name: string;
  quantity: number;
  item: DemoItem;
  isAmount: boolean;
}

const { t } = useText();
const { query: { itemId, named } } = useRoute();
const RECORDS = 3;

const list = useListView({
  viewKey: 'demo.served',
  title: textKey('web.demo.title'),
  columns: listColumns<Line>()([
    { key: 'name', label: textKey('web.demo.name'), value: ({ name }) => name, sortField: 'name', hideable: false },
    { key: 'quantity', label: textKey('web.demo.quantity'), type: 'number', value: ({ quantity }) => quantity,
      sortField: 'quantity' },
  ]),
  rowKey: ({ key }) => key,
  defaultSort: { field: 'name', direction: 'asc' },
  subRowsOnDemand: {
    has: ({ item, isAmount }) => !isAmount && item.lines.length > 0,
    load: async ({ item }) => (await demoApi.get(item.id)).lines.map(({ amount }, index) => (
      { key: `${item.id}/${index}`, name: `${item.name} no. ${index + 1}`, quantity: amount, item, isAmount: true })),
    ...(named === undefined ? {} : { label: ({ name }: Line) => `${name}: ${t('web.demo.lines')}` }),
  },
  filters: {
    item: recordFilter(textKey('web.demo.name'), {
      async search(text, signal) {
        const { content, totalElements } = await demoApi.list({ page: 0, size: RECORDS, sort: ['name,asc'], q: text }, signal);
        return { records: content.map(({ id, name }) => ({ value: String(id), label: name })), total: totalElements };
      },
      nameOf: async (id) => (await demoApi.get(Number(id))).name,
    }),
    category: choiceFilter(textKey('web.demo.category'), () => CATEGORIES.map((name) => ({ value: name, label: name }))),
  },
  ...(isRecordId(itemId) ? { presetFilters: { item: itemId } } : {}),
  async load(query, signal) {
    const page = await demoApi.list({ ...pageParams(query), id: query.filters.item || undefined,
      category: query.filters.category || undefined }, signal, listHeaders(query));
    return { ...page, content: page.content.map((item) => (
      { key: String(item.id), name: item.name, quantity: item.quantity, item, isAmount: false })) };
  },
  exportFile: async (query, signal) => new Blob([await demoApi.file({ ...pageParams(query),
    category: query.filters.category || undefined }, signal, listHeaders(query))], { type: 'text/csv' }),
});
</script>

<template>
  <DataTable :list="list" />
</template>
