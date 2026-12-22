<script setup lang="ts">
import { ref, useId, useTemplateRef } from 'vue';
import type { LeaveRequests } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { booleanFilter, containsText, DataTable, listColumns, listHeaders, pageLocally, useListView } from '@/shared/list';
import {
  ListAndPanel, OrderToggle, PageNote, RecordLink, RecordMessage, RecordOrderList, SectionHead, useChosenRecord,
  useRecordActions, type RecordPanelHandle,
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
const headingId = useId();
const creating = ref(false);
const ordering = ref(false);
/** Counts the changes of container types: the panel and the order read again. */
const revision = ref(0);
const chosen = useChosenRecord('locations', 'containerType',
  useTemplateRef<RecordPanelHandle<ContainerType>>('panel'));

const columns = listColumns<ContainerType>()([
  { key: 'name', label: textKey('web.locations.containerType.name'), value: (type) => type.name, sortField: 'name',
    hideable: false, width: { min: 6, max: 14 } },
  { key: 'sortOrder', label: textKey('web.locations.sortOrder'), type: 'number', value: (type) => type.sortOrder,
    sortField: 'sortOrder' },
  { key: 'tareWeight', label: textKey('web.locations.containerType.tareWeight'), type: 'number',
    value: (type) => type.tareWeight, sortField: 'tareWeight', fractionDigits: AMOUNT_FRACTION_DIGITS },
  { key: 'capacity', label: textKey('web.locations.containerType.capacityColumn'), singleLine: true,
    value: ({ capacityAmount, capacityUnit }) => (capacityAmount === undefined || capacityUnit === undefined ? undefined
      : format.amount(capacityAmount, capacityUnit.abbreviation)) },
  { key: 'note', label: textKey('web.locations.containerType.note'), value: (type) => type.note,
    width: { min: 5, max: 14 } },
  // the contract gives one count of all uses, not the stock entries alone
  { key: 'usageCount', label: textKey('web.locations.containerType.usageCount'), type: 'number',
    value: (type) => type.usageCount },
  { key: 'active', label: textKey('web.locations.containerType.active'), type: 'boolean', value: (type) => type.active,
    sortField: 'active' },
]);

const actions = useRecordActions<ContainerType>({
  chosen,
  refresh: () => refresh(),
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
  rowActionsDisabled: () => actions.busy.value,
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

function refresh(): Promise<void> {
  revision.value += 1;
  return containerTypes.reload();
}

/** The panel goes on with the new version and the table, back in place, shows the new order. */
function orderSaved(before: readonly ContainerType[], saved: readonly ContainerType[]): Promise<void> {
  chosen.takeOwnChanges(before, saved);
  return containerTypes.reload();
}

async function created(type: ContainerType, save: LeaveRequests): Promise<void> {
  creating.value = false;
  await chosen.showCreated(type.id, save);
  await refresh();
}
</script>

<template>
  <div class="container-types" role="group" :aria-labelledby="headingId" tabindex="-1" data-focus-home>
    <SectionHead :id="headingId" :title="t('web.locations.containerType.title')">
      <template v-if="canWrite">
        <OrderToggle v-model="ordering" />
        <UiButton icon="add" :label="t('web.locations.containerType.new')" @click="creating = true" />
      </template>
    </SectionHead>
    <ListAndPanel>
      <template #list>
        <RecordOrderList v-if="canWrite && ordering" :label="t('web.locations.containerType.orderTitle')"
          :load="loadAllContainerTypes" :save="reorderContainerTypes" :revision="revision" @saved="orderSaved">
          <template #item="{ record }">
            <UiBadge v-if="!record.active" tone="muted">{{ t('web.locations.inactive') }}</UiBadge>
          </template>
        </RecordOrderList>
        <template v-else>
          <RecordMessage :changes="actions" />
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
          :id-param="chosen.param.value" :can-write="canWrite" :revision="revision"
          :chosen-here="chosen.chosenHere.value" @changed="refresh()" />
        <PageNote v-else placeholder>{{ t('web.locations.containerType.choose') }}</PageNote>
        <PageNote>{{ t('web.locations.containerType.explanation') }}</PageNote>
      </template>
    </ListAndPanel>
    <ContainerTypeCreateDialog v-if="canWrite" :open="creating" @close="creating = false" @created="created" />
  </div>
</template>

<style scoped>
.container-types {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
