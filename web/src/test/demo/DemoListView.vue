<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useDeletion } from '@/shared/composables/deletion';
import { textKey, useText } from '@/shared/i18n';
import {
  booleanFilter, choiceFilter, DataTable, dateRangeFilter, listColumns, listHeaders, multiChoiceFilter, numberRangeFilter,
  pageParams, textFilter, useListView,
} from '@/shared/list';
import { UiButton, UiMessage, UiPageHeader, type MenuEntry } from '@/shared/ui';
import DemoCreateDialog from './DemoCreateDialog.vue';
import { demoApi, type DemoItem } from './demoServer';

/** A list page as CLAUDE.md describes it ("How to build a list page"), on the test-only demo resource. */
const { t } = useText();
const route = useRoute();
const router = useRouter();
const deletion = useDeletion();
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

function actions(item: DemoItem): MenuEntry[] {
  return [
    { kind: 'action', id: 'edit', label: t('web.demo.edit'), icon: 'edit',
      select: () => void router.push({ name: 'demoEdit', params: { id: item.id } }) },
    { kind: 'action', id: 'delete', label: t('web.demo.delete'), icon: 'delete',
      select: () => void deletion.remove({ name: item.name, version: item.version,
        send: (headers) => demoApi.remove(item.id, headers), done: () => list.reload(),
        refresh: () => list.reload() }) },
  ];
}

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
    categories: multiChoiceFilter(textKey('web.demo.categories'),
      () => categories.value.map((category) => ({ value: category, label: category }))),
    quantity: numberRangeFilter(textKey('web.demo.quantityRange'), 4),
  },
  /** The group comes from the address (a sub-list of a parent record would take its id the same way). */
  context: () => ({ group: typeof route.query.group === 'string' ? route.query.group : undefined }),
  rowActions: actions,
  /** Test support: `?actions=off` stands for a permission the user lost while the page is open. */
  showRowActions: () => route.query.actions !== 'off',
  load: (query, signal) => demoApi.list({
    ...pageParams(query),
    q: query.search || undefined,
    category: query.filters.category || undefined,
    active: query.filters.active ?? undefined,
    from: query.filters.bestBefore.from || undefined,
    to: query.filters.bestBefore.to || undefined,
    note: query.filters.note || undefined,
    categories: query.filters.categories.length === 0 ? undefined : [...query.filters.categories],
    minQuantity: query.filters.quantity.min || undefined,
    maxQuantity: query.filters.quantity.max || undefined,
    group: query.context.group,
  }, signal, listHeaders(query)),
});
</script>

<template>
  <UiPageHeader :title="t('web.demo.title')">
    <template #actions>
      <UiButton icon="add" :label="t('web.demo.new')" @click="creating = true" />
    </template>
  </UiPageHeader>
  <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
    @dismiss="deletion.dismiss()">
    {{ deletion.message.value }}
  </UiMessage>
  <DataTable :list="list">
    <template #cell-name="{ row, text }">
      <RouterLink :to="{ name: 'demoEdit', params: { id: row.id } }">{{ text }}</RouterLink>
    </template>
  </DataTable>
  <DemoCreateDialog :open="creating" @close="creating = false" @created="creating = false; list.reload({ toFirstPage: true })" />
</template>
