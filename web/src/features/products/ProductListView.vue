<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import { api, call } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { PRODUCT_KINDS } from '@/shared/i18n/dynamicKeys';
import {
  booleanFilter, choiceFilter, DataTable, listColumns, listHeaders, pageParams, useListView,
} from '@/shared/list';
import {
  RecordMessage, useRecordActions, useRecordChanges, useReferenceList, type ReferenceList,
} from '@/shared/record';
import { UiButton, UiMessage, UiPageHeader, type ChoiceOption, type MenuEntry } from '@/shared/ui';
import { productBody, productValues } from './productForm';
import {
  deleteProduct, loadLocations, loadParentProducts, loadProduct, loadProductGroups, loadStores, loadTags, updateProduct,
  type Product,
} from './productsApi';
import ProductTags from './ProductTags.vue';
import { ProductsRoute } from './routeNames';

/**
 * The products (master data → products): an ordinary list (W00.6) with every filter and sort order of the API; the name
 * leads to the product (W04). The row menu copies, deactivates and deletes (W04.7, FM-P-8).
 */
const { t } = useText();
const format = useFormat();
const router = useRouter();
const session = useSessionStore();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));

const changes = useRecordChanges({ refresh });
const actions = useRecordActions<Product>({
  // no product is shown beside the list
  chosen: { dropDeleted: () => Promise.resolve(), takeOwnChanges: () => undefined },
  section: { changes, refresh },
  isUsed: ({ usage }) => usage.total > 0,
  remove: deleteProduct,
  activation: {
    inUseCode: 'PRODUCT_IN_USE',
    load: loadProduct,
    save: (product, active) => updateProduct(product.id,
      { ...productBody(productValues(product)), active, version: product.version }),
  },
});

const columns = listColumns<Product>()([
  { key: 'name', label: textKey('web.products.name'), value: (product) => product.name, sortField: 'name',
    hideable: false, width: { min: 10, max: 18 } },
  { key: 'productGroup', label: textKey('web.products.group'), value: (product) => product.productGroup?.name,
    sortField: 'productGroup', width: { min: 10, max: 14 } },
  { key: 'tags', label: textKey('web.products.tags.label'), width: { min: 6, max: 14 },
    value: (product) => product.keys.map(({ name }) => name).join(', ') },
  { key: 'parentProduct', label: textKey('web.products.parent'), value: (product) => product.parentProduct?.name,
    width: { min: 7, max: 12 }, hiddenByDefault: true },
  { key: 'kind', label: textKey('web.products.kind'), value: (product) => t(enumKey('ProductKind', product.kind)),
    sortField: 'kind', hiddenByDefault: true },
  { key: 'stockUnit', label: textKey('web.products.amounts.stockUnit'), value: (product) => product.stockUnit.name },
  { key: 'minStockAmount', label: textKey('web.products.minStock'), sortField: 'minStockAmount', singleLine: true,
    value: ({ minStockAmount, stockUnit }) => (minStockAmount === undefined ? undefined
      : format.amount(minStockAmount, stockUnit.abbreviation)) },
  { key: 'defaultLocation', label: textKey('web.products.storage.defaultLocation'),
    value: (product) => product.defaultLocation?.name, sortField: 'defaultLocation', width: { min: 7, max: 12 } },
  { key: 'defaultStore', label: textKey('web.products.store'), value: (product) => product.defaultStore?.name,
    sortField: 'defaultStore', width: { min: 7, max: 12 }, hiddenByDefault: true },
  { key: 'stockTracked', label: textKey('web.products.stockTracked'), type: 'boolean',
    value: (product) => product.stockTracked, sortField: 'stockTracked', hiddenByDefault: true },
  { key: 'active', label: textKey('web.products.active'), type: 'boolean', value: (product) => product.active,
    sortField: 'active' },
]);

function rowActions(product: Product): MenuEntry[] {
  return [
    { kind: 'action', id: 'copy', label: t('web.products.copy.action'),
      select: () => void router.push({ name: ProductsRoute.COPY, params: { id: product.id } }) },
    ...actions.entries(product),
  ];
}

/** The records of a filter; inactive ones too, as products may still have them. */
function optionsOf(list: ReferenceList<{ id: number; name: string; active: boolean }>): () => readonly ChoiceOption[] {
  return () => (list.records.value ?? []).map(({ id, name, active }) => ({ value: String(id),
    label: active ? name : t('web.products.choice.inactive', [name]) }));
}
const groups = optionsOf(useReferenceList(loadProductGroups));
const tags = optionsOf(useReferenceList(loadTags));
const locations = optionsOf(useReferenceList(loadLocations));
const stores = optionsOf(useReferenceList(loadStores));
const parents = optionsOf(useReferenceList(loadParentProducts));

const idOf = (value: string): number | undefined => (value === '' ? undefined : Number(value));

const products = useListView({
  viewKey: 'products.list',
  title: textKey('web.products.title'),
  search: textKey('web.products.search'),
  columns,
  rowKey: (product) => product.id,
  defaultSort: { field: 'name', direction: 'asc' },
  rowActions,
  showRowActions: () => canWrite.value,
  rowActionsDisabled: () => changes.busy.value,
  filters: {
    active: booleanFilter(textKey('web.products.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
    group: choiceFilter(textKey('web.products.group'), groups),
    tag: choiceFilter(textKey('web.products.tags.filter'), tags),
    location: choiceFilter(textKey('web.products.storage.defaultLocation'), locations),
    store: choiceFilter(textKey('web.products.store'), stores),
    stockTracked: booleanFilter(textKey('web.products.stockTracked'),
      { yes: textKey('web.products.filter.tracked'), no: textKey('web.products.filter.notTracked') }),
    kind: choiceFilter(textKey('web.products.kind'),
      () => PRODUCT_KINDS.map((kind) => ({ value: kind, label: t(enumKey('ProductKind', kind)) }))),
    topLevel: booleanFilter(textKey('web.products.filter.level'),
      { yes: textKey('web.products.filter.topLevel'), no: textKey('web.products.filter.children') }),
    parent: choiceFilter(textKey('web.products.parent'), parents),
  },
  load: (query, signal) => call(api.listProducts({
    query: {
      ...pageParams(query),
      q: query.search || undefined,
      active: query.filters.active ?? undefined,
      kind: PRODUCT_KINDS.find((kind) => kind === query.filters.kind),
      productGroupId: idOf(query.filters.group),
      parentProductId: idOf(query.filters.parent),
      topLevel: query.filters.topLevel ?? undefined,
      keyId: idOf(query.filters.tag),
      locationId: idOf(query.filters.location),
      storeId: idOf(query.filters.store),
      stockTracked: query.filters.stockTracked ?? undefined,
    },
    signal, headers: listHeaders(query),
  })),
});

function refresh(): Promise<void> {
  return products.reload();
}
</script>

<template>
  <UiPageHeader :title="t('web.products.title')">
    <template v-if="canWrite" #actions>
      <UiButton icon="add" :label="t('web.products.new')" @click="router.push({ name: ProductsRoute.NEW })" />
    </template>
  </UiPageHeader>
  <div class="products">
    <UiMessage v-if="!canWrite" tone="info" politeness="polite">
      {{ t('web.products.readOnly', [t(enumKey('Permission', 'MASTERDATA_WRITE'))]) }}
    </UiMessage>
    <RecordMessage :changes="changes" :actions="actions" />
    <DataTable :list="products">
      <template #cell-name="{ row, text }">
        <RouterLink :to="{ name: ProductsRoute.DETAIL, params: { id: row.id } }">{{ text }}</RouterLink>
      </template>
      <template #cell-tags="{ row }">
        <ProductTags v-if="row.keys.length > 0" :tags="row.keys" />
        <template v-else>–</template>
      </template>
    </DataTable>
  </div>
</template>

<style scoped>
.products {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
