<script setup lang="ts">
import { useTemplateRef } from 'vue';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { booleanFilter, containsText, DataTable, listColumns, listHeaders, pageLocally, useListView } from '@/shared/list';
import {
  ListAndPanel, OrderToggle, PageNote, RecordLink, RecordMessage, RecordOrderList, RecordSection, useChosenRecord,
  useRecordActions, useRecordSection, type RecordPanelHandle,
} from '@/shared/record';
import { UiBadge, UiButton } from '@/shared/ui';
import ContainerTypeCreateDialog from './ContainerTypeCreateDialog.vue';
import { containerTypeBody, containerTypeValues } from './containerTypeForm';
import ContainerTypePanel from './ContainerTypePanel.vue';
import { AMOUNT_FRACTION_DIGITS } from './limits';
import {
  deleteContainerType, loadAllContainerTypes, loadContainerType, reorderContainerTypes, updateContainerType,
  type ContainerType,
} from './locationsApi';

/** W08.4, FM-CT-1: the container types with the chosen one beside them; "change order" shows all in their order. */
const props = defineProps<{ canWrite: boolean }>();
const { t, locale } = useText();
const format = useFormat();
const chosen = useChosenRecord('locations', 'containerType',
  useTemplateRef<RecordPanelHandle<ContainerType>>('panel'), { yieldsTo: ['location'] });

/** Shown in its own order: a new container type is the last one, so the table stays on its page after creating. */
const section = useRecordSection<ContainerType>({ chosen, reload: (): Promise<void> => containerTypes.reload() });
const { creating, ordering, revision } = section;

const columns = listColumns<ContainerType>()([
  { key: 'name', label: textKey('web.locations.containerType.name'), value: (type) => type.name, sortField: 'name',
    hideable: false, width: { min: 6, max: 14 } },
  { key: 'sortOrder', label: textKey('web.locations.sortOrder'), type: 'number', value: (type) => type.sortOrder,
    sortField: 'sortOrder', hiddenByDefault: true },
  { key: 'tareWeight', label: textKey('web.locations.containerType.tareWeight'), type: 'number',
    value: (type) => type.tareWeight, sortField: 'tareWeight', fractionDigits: AMOUNT_FRACTION_DIGITS },
  { key: 'capacity', label: textKey('web.locations.containerType.capacityColumn'), singleLine: true,
    value: ({ capacityAmount, capacityUnit }) => (capacityAmount === undefined || capacityUnit === undefined ? undefined
      : format.amount(capacityAmount, capacityUnit.abbreviation)) },
  { key: 'note', label: textKey('web.locations.containerType.note'), value: (type) => type.note,
    width: { min: 6.5, max: 14 } },
  // the contract gives one count of all uses, not the stock entries alone
  { key: 'usageCount', label: textKey('web.locations.containerType.usageCount'), type: 'number',
    value: (type) => type.usageCount },
  { key: 'active', label: textKey('web.locations.containerType.active'), type: 'boolean', value: (type) => type.active,
    sortField: 'active' },
]);

const actions = useRecordActions<ContainerType>({
  chosen,
  section,
  isUsed: ({ usageCount }) => usageCount > 0,
  remove: deleteContainerType,
  activation: {
    inUseCode: 'CONTAINER_TYPE_IN_USE',
    load: loadContainerType,
    save: (type, active) => updateContainerType(type.id,
      { ...containerTypeBody(containerTypeValues(type)), active, version: type.version }),
  },
});

const containerTypes = useListView({
  viewKey: 'locations.containerTypes',
  title: textKey('web.locations.containerType.title'),
  search: textKey('web.locations.search'),
  columns,
  rowKey: (type) => type.id,
  compact: true,
  defaultSort: { field: 'sortOrder', direction: 'asc' },
  isSelected: (type) => type.id === chosen.id.value,
  rowActions: actions.entries,
  showRowActions: () => props.canWrite,
  rowActionsDisabled: () => section.changes.busy.value,
  filters: {
    active: booleanFilter(textKey('web.locations.containerType.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
  },
  // the endpoint has no name search, so the few container types of a household are searched here
  load: async (query, signal) => pageLocally(await loadAllContainerTypes(signal, listHeaders(query)), query, {
    columns,
    matches: (type, search) => containsText(type.name, search),
    passes: (type, filters) => filters.active === null || type.active === filters.active,
  }, locale.value),
});
</script>

<template>
  <RecordSection :title="t('web.locations.containerType.title')">
    <template v-if="canWrite" #actions>
      <OrderToggle v-model="ordering" />
      <UiButton icon="add" :label="t('web.locations.containerType.new')" @click="creating = true" />
    </template>
    <ListAndPanel>
      <template #list>
        <RecordMessage :changes="section.changes" :actions="actions" />
        <RecordOrderList v-if="canWrite && ordering" :label="t('web.locations.containerType.orderTitle')"
          :load="loadAllContainerTypes" :save="reorderContainerTypes" :revision="revision" :changes="section.changes"
          :saved="section.orderSaved">
          <template #item="{ record }">
            <span>{{ record.name }}</span>
            <UiBadge v-if="!record.active" tone="muted">{{ t('web.locations.inactive') }}</UiBadge>
          </template>
        </RecordOrderList>
        <template v-else>
          <DataTable :list="containerTypes">
            <template #cell-name="{ row, text }">
              <RecordLink :chosen="chosen" :record-id="row.id">{{ text }}</RecordLink>
            </template>
          </DataTable>
          <PageNote>{{ t('web.locations.containerType.deleteHint') }}</PageNote>
        </template>
      </template>
      <template #panel>
        <ContainerTypePanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel"
          :id-param="chosen.param.value" :can-write="canWrite" :revision="revision" :changes="section.changes"
          :chosen-here="chosen.chosenHere.value" @changed="section.refresh()" />
        <PageNote v-else placeholder>{{ canWrite ? t('web.locations.containerType.choose')
          : t('web.locations.containerType.chooseToView') }}</PageNote>
        <PageNote>{{ t('web.locations.containerType.explanation') }}</PageNote>
      </template>
    </ListAndPanel>
    <ContainerTypeCreateDialog v-if="canWrite" :open="creating" @close="creating = false" @created="section.created" />
  </RecordSection>
</template>
