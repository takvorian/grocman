<script setup lang="ts">
import { useTemplateRef, watch } from 'vue';
import { api, call } from '@/api';
import { textKey, useText } from '@/shared/i18n';
import { booleanFilter, DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import {
  ListAndPanel, PageNote, RecordLink, RecordMessage, RecordSection, useChosenRecord, useRecordActions,
  useRecordSection, type RecordPanelHandle,
} from '@/shared/record';
import { UiButton, UiColorMarker } from '@/shared/ui';
import StateCreateDialog from './StateCreateDialog.vue';
import { stateBody, stateValues } from './stateForm';
import StatePanel from './StatePanel.vue';
import { deleteState, loadState, updateState, type State } from './statesApi';

/** W09.1, FM-ST-1: the states with the chosen one beside them. */
const props = defineProps<{
  canWrite: boolean;
  /** Counts the reasons outside this list to read the states again: a changed action uses states, one refused shows that
   * someone else changed them. */
  outsideRevision: number;
}>();
/** The states changed: whatever names or offers them reads them again. */
const emit = defineEmits<{ changed: [] }>();
const { t } = useText();
const chosen = useChosenRecord('actionsStates', 'state', useTemplateRef<RecordPanelHandle<State>>('panel'));
const section = useRecordSection<State>({ chosen, reload: (options): Promise<void> => states.reload(options) });
const { creating, revision } = section;
watch(revision, () => emit('changed'));

const columns = listColumns<State>()([
  { key: 'name', label: textKey('web.states.name'), value: (state) => state.name, sortField: 'name', hideable: false,
    width: { min: 7, max: 16 } },
  { key: 'color', label: textKey('web.states.state.color'), value: (state) => state.color, width: { min: 5, max: 12 } },
  { key: 'usage', label: textKey('web.states.usage'), type: 'number', value: ({ usage }) => usage.total },
  { key: 'active', label: textKey('web.states.active'), type: 'boolean', value: (state) => state.active,
    sortField: 'active' },
]);

const actions = useRecordActions<State>({
  chosen,
  section,
  isUsed: ({ usage }) => usage.total > 0,
  remove: deleteState,
  activation: {
    inUseCode: 'STATE_IN_USE',
    load: loadState,
    save: (state, active) => updateState(state.id, { ...stateBody(stateValues(state)), active, version: state.version }),
  },
});

const states = useListView({
  viewKey: 'states.states',
  title: textKey('web.states.state.title'),
  search: textKey('web.states.search'),
  columns,
  rowKey: (state) => state.id,
  compact: true,
  defaultSort: { field: 'name', direction: 'asc' },
  isSelected: (state) => state.id === chosen.id.value,
  rowActions: actions.entries,
  showRowActions: () => props.canWrite,
  rowActionsDisabled: () => section.changes.busy.value,
  filters: {
    active: booleanFilter(textKey('web.states.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
  },
  load: (query, signal) => call(api.listStates({
    query: { ...pageParams(query), q: query.search || undefined, active: query.filters.active ?? undefined },
    signal, headers: listHeaders(query),
  })),
});
watch(() => props.outsideRevision, () => states.reload());
</script>

<template>
  <RecordSection :title="t('web.states.state.title')">
    <template v-if="canWrite" #actions>
      <UiButton icon="add" :label="t('web.states.state.new')" @click="creating = true" />
    </template>
    <ListAndPanel>
      <template #list>
        <RecordMessage :changes="section.changes" :actions="actions" />
        <DataTable :list="states">
          <template #cell-name="{ row, text }">
            <RecordLink :chosen="chosen" :record-id="row.id">{{ text }}</RecordLink>
          </template>
          <template #cell-color="{ row }"><UiColorMarker :color="row.color" :label="row.name" /></template>
        </DataTable>
        <PageNote>{{ t('web.states.state.deleteHint') }}</PageNote>
      </template>
      <template #panel>
        <StatePanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel"
          :id-param="chosen.param.value" :can-write="canWrite" :revision="revision + outsideRevision"
          :changes="section.changes" :chosen-here="chosen.chosenHere.value" @changed="section.refresh()" />
        <PageNote v-else placeholder>{{ canWrite ? t('web.states.state.choose')
          : t('web.states.state.chooseToView') }}</PageNote>
        <PageNote>{{ t('web.states.state.explanation') }}</PageNote>
      </template>
    </ListAndPanel>
    <StateCreateDialog v-if="canWrite" :open="creating" @close="creating = false" @created="section.created" />
  </RecordSection>
</template>
