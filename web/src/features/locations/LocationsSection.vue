<script setup lang="ts">
import { useTemplateRef } from 'vue';
import { api, call } from '@/api';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { LOCATION_TYPES } from '@/shared/i18n/dynamicKeys';
import {
  booleanFilter, choiceFilter, DataTable, listColumns, listHeaders, pageParams, useListView,
} from '@/shared/list';
import {
  ListAndPanel, OrderToggle, PageNote, RecordLink, RecordMessage, RecordOrderList, RecordSection, useChosenRecord,
  useRecordActions, useRecordSection, type RecordPanelHandle,
} from '@/shared/record';
import { UiBadge, UiButton } from '@/shared/ui';
import LocationCreateDialog from './LocationCreateDialog.vue';
import { locationBody, locationValues } from './locationForm';
import LocationPanel from './LocationPanel.vue';
import {
  deleteLocation, loadAllLocations, loadLocation, reorderLocations, updateLocation, type Location, type LocationType,
} from './locationsApi';

/** W08.1–W08.3: the locations with the chosen one beside them; "change order" shows all of them in their order. */
const props = defineProps<{ canWrite: boolean }>();
const { t } = useText();
const chosen = useChosenRecord('locations', 'location', useTemplateRef<RecordPanelHandle<Location>>('panel'));

/** Shown in its own order: a new location is the last one, so the table stays on its page after creating. */
const section = useRecordSection<Location>({ chosen, reload: (): Promise<void> => locations.reload() });
const { creating, ordering, revision } = section;

const columns = listColumns<Location>()([
  { key: 'name', label: textKey('web.locations.location.name'), value: (location) => location.name, sortField: 'name',
    hideable: false, width: { min: 7, max: 14 } },
  { key: 'sortOrder', label: textKey('web.locations.sortOrder'), type: 'number', value: (location) => location.sortOrder,
    sortField: 'sortOrder', hiddenByDefault: true },
  { key: 'type', label: textKey('web.locations.location.type'), value: (location) =>
    t(enumKey('LocationType', location.type)), sortField: 'type' },
  { key: 'description', label: textKey('web.locations.location.description'), value: (location) => location.description,
    width: { min: 6.5, max: 14 } },
  { key: 'stockEntries', label: textKey('web.locations.stockEntries'), type: 'number',
    value: ({ usage }) => usage.stockEntries },
  { key: 'consumeLocation', label: textKey('web.locations.location.consumeLocation'), type: 'number',
    value: ({ usage }) => usage.consumeLocationForProducts },
  { key: 'defaultLocation', label: textKey('web.locations.location.defaultLocation'), type: 'number',
    value: ({ usage }) => usage.defaultLocationForProducts, hiddenByDefault: true },
  { key: 'active', label: textKey('web.locations.location.active'), type: 'boolean',
    value: (location) => location.active, sortField: 'active' },
]);

const actions = useRecordActions<Location>({
  chosen,
  section,
  isUsed: ({ usage }) => usage.total > 0,
  remove: deleteLocation,
  activation: {
    inUseCode: 'LOCATION_IN_USE',
    load: loadLocation,
    save: (location, active) => updateLocation(location.id,
      { ...locationBody(locationValues(location)), active, version: location.version }),
  },
});

const locations = useListView({
  viewKey: 'locations.list',
  title: textKey('web.locations.location.title'),
  search: textKey('web.locations.search'),
  columns,
  rowKey: (location) => location.id,
  compact: true,
  defaultSort: { field: 'sortOrder', direction: 'asc' },
  isSelected: (location) => location.id === chosen.id.value,
  rowActions: actions.entries,
  showRowActions: () => props.canWrite,
  rowActionsDisabled: () => section.changes.busy.value,
  filters: {
    type: choiceFilter(textKey('web.locations.location.type'),
      () => LOCATION_TYPES.map((type) => ({ value: type, label: t(enumKey('LocationType', type)) }))),
    active: booleanFilter(textKey('web.locations.location.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
  },
  load: (query, signal) => call(api.listLocations({
    query: { ...pageParams(query), q: query.search || undefined,
      type: (query.filters.type || undefined) as LocationType | undefined, active: query.filters.active ?? undefined },
    signal, headers: listHeaders(query),
  })),
});
</script>

<template>
  <RecordSection :title="t('web.locations.location.title')">
    <template v-if="canWrite" #actions>
      <OrderToggle v-model="ordering" />
      <UiButton icon="add" :label="t('web.locations.location.new')" @click="creating = true" />
    </template>
    <ListAndPanel>
      <template #list>
        <RecordMessage :changes="section.changes" :actions="actions" />
        <RecordOrderList v-if="canWrite && ordering" :label="t('web.locations.location.orderTitle')"
          :load="loadAllLocations" :save="reorderLocations" :revision="revision" :changes="section.changes"
          :saved="section.orderSaved">
          <template #item="{ record }">
            <span>{{ record.name }}</span>
            <UiBadge :tone="record.type === 'NORMAL' ? 'neutral' : 'accent'">
              {{ t(enumKey('LocationType', record.type)) }}
            </UiBadge>
            <UiBadge v-if="!record.active" tone="muted">{{ t('web.locations.inactive') }}</UiBadge>
          </template>
        </RecordOrderList>
        <template v-else>
          <DataTable :list="locations">
            <template #cell-name="{ row, text }">
              <RecordLink :chosen="chosen" :record-id="row.id">{{ text }}</RecordLink>
            </template>
            <template #cell-type="{ row, text }">
              <UiBadge :tone="row.type === 'NORMAL' ? 'neutral' : 'accent'">{{ text }}</UiBadge>
            </template>
          </DataTable>
          <PageNote>{{ t('web.locations.location.deleteHint') }}</PageNote>
        </template>
      </template>
      <template #panel>
        <LocationPanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel"
          :id-param="chosen.param.value" :can-write="canWrite" :revision="revision" :changes="section.changes"
          :chosen-here="chosen.chosenHere.value" @changed="section.refresh()" />
        <PageNote v-else placeholder>{{ canWrite ? t('web.locations.location.choose')
          : t('web.locations.location.chooseToView') }}</PageNote>
      </template>
    </ListAndPanel>
    <LocationCreateDialog v-if="canWrite" :open="creating" @close="creating = false" @created="section.created" />
  </RecordSection>
</template>
