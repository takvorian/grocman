<script setup lang="ts">
import { useTemplateRef, watch } from 'vue';
import { api, call } from '@/api';
import { textKey, useText } from '@/shared/i18n';
import { booleanFilter, DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import {
  ListAndPanel, OrderToggle, PageNote, RecordLink, RecordMessage, RecordOrderList, RecordSection, useChosenRecord,
  useRecordActions, useRecordSection, type RecordPanelHandle,
} from '@/shared/record';
import { UiBadge, UiButton, UiColorMarker } from '@/shared/ui';
import StoreCreateDialog from './StoreCreateDialog.vue';
import { storeBody, storeValues } from './storeForm';
import StoreLogo from './StoreLogo.vue';
import StorePanel from './StorePanel.vue';
import { deleteStore, loadAllStores, loadStore, reorderStores, updateStore, type Store } from './storesApi';

/** W10.1: the stores with the chosen one beside them; "change order" shows all of them in their order. */
const props = defineProps<{ canWrite: boolean }>();
const emit = defineEmits<{
  /** The stores or their order have changed: the choice of an order below reads them again. */
  changed: [];
  /** The rows are on the page (once), so what stands below them does not move any more. */
  shown: [];
}>();
const { t } = useText();
const chosen = useChosenRecord('stores', 'store', useTemplateRef<RecordPanelHandle<Store>>('panel'));

/** Shown in its own order: a new store is the last one, so the table stays on its page after creating. */
const section = useRecordSection<Store>({ chosen, reload: (): Promise<void> => {
  emit('changed');
  return stores.reload();
} });
const { creating, ordering, revision, refresh } = section;
/** Someone else changed the stores, as found out in the product groups. */
defineExpose({ refresh });

const columns = listColumns<Store>()([
  { key: 'name', label: textKey('web.stores.store.name'), value: (store) => store.name, sortField: 'name',
    hideable: false, width: { min: 8, max: 12 } },
  // the export says whether there is a logo; without one the table shows the name on the colour (FM-L-2)
  { key: 'logo', label: textKey('web.stores.logo.title'), type: 'boolean',
    value: (store) => store.logoFileId !== undefined },
  { key: 'sortOrder', label: textKey('web.stores.sortOrder'), type: 'number', value: (store) => store.sortOrder,
    sortField: 'sortOrder', hiddenByDefault: true },
  { key: 'color', label: textKey('web.stores.store.color'), value: (store) => store.color, hiddenByDefault: true },
  { key: 'description', label: textKey('web.stores.store.description'), value: (store) => store.description,
    width: { min: 7.5, max: 12 } },
  { key: 'receiptText', label: textKey('web.stores.store.receiptText'), value: (store) => store.receiptText,
    width: { min: 7.5, max: 12 }, hiddenByDefault: true },
  { key: 'products', label: textKey('web.stores.products'), type: 'number', value: ({ usage }) => usage.products },
  { key: 'active', label: textKey('web.stores.store.active'), type: 'boolean', value: (store) => store.active,
    sortField: 'active' },
]);

const actions = useRecordActions<Store>({
  chosen,
  section,
  isUsed: ({ usage }) => usage.total > 0,
  remove: deleteStore,
  activation: {
    inUseCode: 'STORE_IN_USE',
    load: loadStore,
    save: (store, active) => updateStore(store.id,
      { ...storeBody(storeValues(store)), active, version: store.version }),
  },
});

const stores = useListView({
  viewKey: 'stores.list',
  title: textKey('web.stores.store.title'),
  search: textKey('web.stores.search'),
  columns,
  rowKey: (store) => store.id,
  compact: true,
  defaultSort: { field: 'sortOrder', direction: 'asc' },
  isSelected: (store) => store.id === chosen.id.value,
  rowActions: actions.entries,
  showRowActions: () => props.canWrite,
  rowActionsDisabled: () => section.changes.busy.value,
  filters: {
    active: booleanFilter(textKey('web.stores.store.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
  },
  load: (query, signal) => call(api.listStores({
    query: { ...pageParams(query), q: query.search || undefined, active: query.filters.active ?? undefined },
    signal, headers: listHeaders(query),
  })),
});
watch(stores.status, () => emit('shown'), { once: true, flush: 'post' });
</script>

<template>
  <RecordSection :title="t('web.stores.store.title')">
    <template v-if="canWrite" #actions>
      <OrderToggle v-model="ordering" />
      <UiButton icon="add" :label="t('web.stores.store.new')" @click="creating = true" />
    </template>
    <ListAndPanel>
      <template #list>
        <RecordMessage :changes="section.changes" :actions="actions" />
        <RecordOrderList v-if="canWrite && ordering" :label="t('web.stores.store.orderTitle')" :load="loadAllStores"
          :save="reorderStores" :revision="revision" :changes="section.changes" :saved="section.orderSaved">
          <template #item="{ record }">
            <StoreLogo v-if="record.logoFileId !== undefined" :store="record" />
            <UiColorMarker v-else :color="record.color" :label="record.name" />
            <span v-if="record.logoFileId !== undefined">{{ record.name }}</span>
            <UiBadge v-if="!record.active" tone="muted">{{ t('web.stores.inactive') }}</UiBadge>
          </template>
        </RecordOrderList>
        <DataTable v-else :list="stores">
          <template #cell-name="{ row, text }">
            <RecordLink :chosen="chosen" :record-id="row.id">{{ text }}</RecordLink>
          </template>
          <template #cell-logo="{ row }"><StoreLogo :store="row" /></template>
          <template #cell-color="{ text }"><UiColorMarker :color="text" :label="text" /></template>
        </DataTable>
        <PageNote>{{ t('web.stores.store.deleteHint') }}</PageNote>
      </template>
      <template #panel>
        <StorePanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel"
          :id-param="chosen.param.value" :can-write="canWrite" :revision="revision" :changes="section.changes"
          :chosen-here="chosen.chosenHere.value" @changed="section.refresh()" />
        <PageNote v-else placeholder>{{ canWrite ? t('web.stores.store.choose')
          : t('web.stores.store.chooseToView') }}</PageNote>
      </template>
    </ListAndPanel>
    <StoreCreateDialog v-if="canWrite" :open="creating" @close="creating = false" @created="section.created" />
  </RecordSection>
</template>
