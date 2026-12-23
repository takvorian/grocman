<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import { api, call } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { CONVERSION_SCOPES, UNIT_KINDS } from '@/shared/i18n/dynamicKeys';
import {
  booleanFilter, choiceFilter, DataTable, listColumns, listHeaders, pageParams, useListView,
} from '@/shared/list';
import {
  ListAndPanel, PageNote, RecordLink, RecordMessage, useChosenRecord, useRecordActions, useRecordEditing,
  useRecordSection, type RecordPanelHandle,
} from '@/shared/record';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import { ConversionDialog, ConversionList, type ConversionEntry } from '@/shared/units';
import UnitCreateDialog from './UnitCreateDialog.vue';
import UnitPanel from './UnitPanel.vue';
import { deleteUnit, type Unit, type UnitKind } from './unitsApi';

/**
 * W07: the units (W07.1), beside them the chosen one with its conversions (W07.2), the global conversions of all units
 * (W07.3) and how a conversion is found (W07.4). Creating, changing and deleting needs MASTERDATA_WRITE (Q-SEC-7: the
 * actions are absent).
 */
const { t } = useText();
const session = useSessionStore();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));

/** W07.1: the unit in the address (`?unit=7`) and its panel. */
const chosen = useChosenRecord('units', 'unit', useTemplateRef<RecordPanelHandle<Unit>>('panel'));
/** Changes of units and of conversions: they show up in each other's lists and counts, so all read again. */
const section = useRecordSection<Unit>({ chosen, reload: (options): Promise<void> => units.reload(options) });
const { creating, revision, refresh } = section;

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
const actions = useRecordActions<Unit>({ chosen, section, isUsed: (unit) => unit.usageCount > 0, remove: deleteUnit });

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
  rowActionsDisabled: () => section.changes.busy.value,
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

/** The conversion dialog. */
const editing = useRecordEditing<ConversionEntry>(refresh);
/** W07.2, W07.3: the two lists of conversions. */
const UNIT_LIST = { viewKey: 'units.conversions', title: textKey('web.units.conversions.title'),
  scopes: CONVERSION_SCOPES };
const GLOBAL_LIST = { viewKey: 'units.globalConversions', title: textKey('web.units.conversions.globalTitle'),
  only: { scope: 'GLOBAL' as const } };
const changeable = computed(() => (canWrite.value ? 'GLOBAL' as const : undefined));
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
      <RecordMessage :changes="section.changes" :actions="actions" />
      <DataTable :list="units">
        <template #cell-name="{ row, text }">
          <RecordLink :chosen="chosen" :record-id="row.id">{{ text }}</RecordLink>
        </template>
      </DataTable>
      <PageNote>{{ t('web.units.deleteHint') }}</PageNote>
    </template>
    <template #panel>
      <UiMessage v-if="editing.gone.value" :dismiss-label="t('web.list.dismiss')" @dismiss="editing.dismiss()">
        {{ t('web.units.conversions.gone') }}
      </UiMessage>
      <UnitPanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel" v-slot="{ unit }"
        :id-param="chosen.param.value" :can-write="canWrite" :revision="revision" :changes="section.changes"
        :chosen-here="chosen.chosenHere.value" @changed="refresh()">
        <ConversionList v-bind="UNIT_LIST" :heading="t('web.units.conversions.heading', [unit.name])"
          :only="{ unitId: unit.id }" :changeable="changeable" :add-label="t('web.units.conversions.add')"
          :revision="revision" @add="editing.open({ fromUnit: unit })" @edit="editing.open({ conversion: $event })"
          @changed="refresh()" />
      </UnitPanel>
      <PageNote v-else placeholder>{{ canWrite ? t('web.units.choose') : t('web.units.chooseToView') }}</PageNote>
      <ConversionList v-bind="GLOBAL_LIST" :heading="t('web.units.conversions.globalTitle')" :changeable="changeable"
        :add-label="t('web.units.conversions.addGlobal')" :revision="revision" @add="editing.open({})"
        @edit="editing.open({ conversion: $event })" @changed="refresh()" />
      <PageNote>{{ t('web.units.conversions.resolution') }}</PageNote>
    </template>
  </ListAndPanel>
  <template v-if="canWrite">
    <UnitCreateDialog :open="creating" @close="creating = false" @created="section.created" />
    <ConversionDialog v-if="editing.entry.value !== undefined" :key="editing.opening.value"
      :entry="editing.entry.value" :hint="t('web.units.conversion.hint')"
      :title="editing.entry.value.conversion === undefined ? t('web.units.conversion.newTitle')
        : t('web.units.conversion.editTitle')" @close="editing.close()" @saved="editing.saved()" @changed="refresh()"
      @gone="editing.deleted()" />
  </template>
</template>

<style scoped>
.units__read-only {
  margin-bottom: var(--app-space-4);
}
</style>
