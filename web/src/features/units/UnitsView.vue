<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue';
import { api, call } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import type { LeaveRequests } from '@/shared/form';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { UNIT_KINDS } from '@/shared/i18n/dynamicKeys';
import {
  booleanFilter, choiceFilter, DataTable, listColumns, listHeaders, pageParams, useListView,
} from '@/shared/list';
import {
  ListAndPanel, PageNote, RecordLink, RecordMessage, useChosenRecord, useRecordActions, type RecordPanelHandle,
} from '@/shared/record';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import ConversionDialog from './ConversionDialog.vue';
import ConversionList from './ConversionList.vue';
import UnitCreateDialog from './UnitCreateDialog.vue';
import UnitPanel from './UnitPanel.vue';
import { deleteUnit, type ConversionEntry, type Unit, type UnitKind } from './unitsApi';

/**
 * W07: the units (W07.1), beside them the chosen one with its conversions (W07.2), the global conversions of all units
 * (W07.3) and how a conversion is found (W07.4). Creating, changing and deleting needs MASTERDATA_WRITE (Q-SEC-7: the
 * actions are absent).
 */
const { t } = useText();
const session = useSessionStore();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const creating = ref(false);
/** Counts the changes of units and conversions: they show up in each other's lists and counts, so all read again. */
const revision = ref(0);

/** W07.1: the unit in the address (`?unit=7`) and its panel. */
const chosen = useChosenRecord('units', 'unit', useTemplateRef<RecordPanelHandle<Unit>>('panel'));

/** In rem: a long name wraps instead of widening the list beside the panel (Q-UX-1). */
const NAME_WIDTH = { min: 5.5, max: 14 };
const ABBREVIATION_WIDTH = { min: 4, max: 8 };

const columns = listColumns<Unit>()([
  { key: 'name', label: textKey('web.units.unit.name'), value: (unit) => unit.name, sortField: 'name',
    hideable: false, width: NAME_WIDTH },
  // the API cannot sort by the plural
  { key: 'namePlural', label: textKey('web.units.unit.namePlural'), value: (unit) => unit.namePlural,
    width: NAME_WIDTH },
  { key: 'abbreviation', label: textKey('web.units.unit.abbreviation'), value: (unit) => unit.abbreviation,
    sortField: 'abbreviation', width: ABBREVIATION_WIDTH },
  { key: 'kind', label: textKey('web.units.unit.kind'), value: (unit) => t(enumKey('UnitKind', unit.kind)),
    sortField: 'kind' },
  { key: 'decimals', label: textKey('web.units.unit.decimalsColumn'), type: 'number', value: (unit) => unit.decimals,
    sortField: 'decimals' },
  { key: 'active', label: textKey('web.units.unit.active'), type: 'boolean', value: (unit) => unit.active,
    sortField: 'active' },
  { key: 'usageCount', label: textKey('web.units.unit.usageCount'), type: 'number', value: (unit) => unit.usageCount,
    hiddenByDefault: true },
]);

/** W07.4: a unit in use cannot be deleted, only deactivated (in its form); its delete action is therefore absent. */
const actions = useRecordActions<Unit>({ chosen, refresh: () => refresh(), isUsed: (unit) => unit.usageCount > 0,
  remove: deleteUnit });

const units = useListView({
  viewKey: 'units.list',
  title: textKey('web.nav.units'),
  search: textKey('web.units.search'),
  columns,
  rowKey: (unit) => unit.id,
  compact: true,
  isSelected: (unit) => unit.id === chosen.id.value,
  rowActions: actions.entries,
  showRowActions: () => canWrite.value,
  filters: {
    kind: choiceFilter(textKey('web.units.unit.kind'),
      () => UNIT_KINDS.map((kind) => ({ value: kind, label: t(enumKey('UnitKind', kind)) }))),
    active: booleanFilter(textKey('web.units.unit.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
  },
  load: (query, signal) => call(api.listUnits({
    query: { ...pageParams(query), q: query.search || undefined,
      kind: (query.filters.kind || undefined) as UnitKind | undefined, active: query.filters.active ?? undefined },
    signal, headers: listHeaders(query),
  })),
});

function refresh(options?: { toFirstPage: boolean }): Promise<void> {
  revision.value += 1;
  return units.reload(options);
}

/** M1-W0 (4): a link or Back the user chose while the dialog saved wins over showing the new unit. */
async function created(unit: Unit, save: LeaveRequests): Promise<void> {
  creating.value = false;
  await chosen.showCreated(unit.id, save);
  await refresh({ toFirstPage: true });
}

/** What the conversion dialog edits; it is open at once, so nothing else can be started while it loads the units. */
const editing = ref<ConversionEntry>();
/** Counts the openings: each gets a dialog of its own, so an answer meant for one never reaches the next. */
const opening = ref(0);
const conversionGone = ref(false);

function openConversion(entry: ConversionEntry): void {
  conversionGone.value = false;
  opening.value += 1;
  editing.value = entry;
}

function conversionSaved(): Promise<void> {
  editing.value = undefined;
  return refresh();
}

function conversionDeleted(): Promise<void> {
  editing.value = undefined;
  conversionGone.value = true;
  return refresh();
}
</script>

<template>
  <UiPageHeader :title="t('web.nav.units')">
    <template v-if="canWrite" #actions>
      <UiButton icon="add" :label="t('web.units.new')" @click="creating = true" />
    </template>
  </UiPageHeader>
  <UiMessage v-if="!canWrite" class="units__read-only" tone="info">
    {{ t('web.units.readOnly', [t(enumKey('Permission', 'MASTERDATA_WRITE'))]) }}
  </UiMessage>
  <ListAndPanel>
    <template #list>
      <RecordMessage :changes="actions" />
      <DataTable :list="units">
        <template #cell-name="{ row, text }">
          <RecordLink :chosen="chosen" :record-id="row.id">{{ text }}</RecordLink>
        </template>
      </DataTable>
      <PageNote>{{ t('web.units.deleteHint') }}</PageNote>
    </template>
    <template #panel>
      <UiMessage v-if="conversionGone" :dismiss-label="t('web.list.dismiss')" @dismiss="conversionGone = false">
        {{ t('web.units.conversions.gone') }}
      </UiMessage>
      <UnitPanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel" v-slot="{ unit }"
        :id-param="chosen.param.value" :can-write="canWrite" :revision="revision"
        :chosen-here="chosen.chosenHere.value" @changed="refresh()">
        <ConversionList :unit="unit" :can-write="canWrite" :revision="revision"
          @add="openConversion({ fromUnit: unit })" @edit="openConversion({ conversion: $event })"
          @changed="refresh()" />
      </UnitPanel>
      <PageNote v-else placeholder>{{ t('web.units.choose') }}</PageNote>
      <ConversionList :can-write="canWrite" :revision="revision" @add="openConversion({})"
        @edit="openConversion({ conversion: $event })" @changed="refresh()" />
      <PageNote>{{ t('web.units.conversions.resolution') }}</PageNote>
    </template>
  </ListAndPanel>
  <template v-if="canWrite">
    <UnitCreateDialog :open="creating" @close="creating = false" @created="created" />
    <ConversionDialog v-if="editing !== undefined" :key="opening" :entry="editing" @close="editing = undefined"
      @saved="conversionSaved" @changed="refresh()" @gone="conversionDeleted" />
  </template>
</template>

<style scoped>
.units__read-only {
  margin-bottom: var(--app-space-4);
}
</style>
