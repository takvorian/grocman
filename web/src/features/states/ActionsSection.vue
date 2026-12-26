<script setup lang="ts">
import { useTemplateRef, watch } from 'vue';
import { api, call } from '@/api';
import { enumKey, textKey, useText } from '@/shared/i18n';
import { booleanFilter, DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import {
  ListAndPanel, PageNote, RecordLink, RecordMessage, RecordSection, useChosenRecord, useRecordActions,
  useRecordSection, type RecordPanelHandle, type ReferenceList,
} from '@/shared/record';
import { ACTION_ICON_NAMES } from '@/shared/transitions';
import { UiButton, UiIcon } from '@/shared/ui';
import ActionCreateDialog from './ActionCreateDialog.vue';
import { actionBody, actionValues } from './actionForm';
import ActionPanel from './ActionPanel.vue';
import { proposedStateNow, useStateLabel } from './offeredStates';
import ProposedState from './ProposedState.vue';
import { deleteAction, loadAction, updateAction, type Action, type State } from './statesApi';

/** W09.1, FM-ST-1: the actions with the chosen one beside them. */
const props = defineProps<{
  canWrite: boolean;
  /** Every state: the choices of the proposed state, and its colour in the list. */
  states: ReferenceList<State>;
  /** Counts the changes of the states: the actions name them, so they are read again. */
  statesRevision: number;
  /** Counts the changes of the state changes (W09.2): they use the actions. */
  usesRevision: number;
}>();
/** `changed`: they count as uses of the states. `statesOutdated`: the server knows newer states than the page. */
const emit = defineEmits<{ changed: []; statesOutdated: [] }>();
const { t } = useText();
const stateLabel = useStateLabel();
const chosen = useChosenRecord('actionsStates', 'action', useTemplateRef<RecordPanelHandle<Action>>('panel'),
  { yieldsTo: ['state'] });
const section = useRecordSection<Action>({ chosen, reload: (options): Promise<void> => list.reload(options) });
const { creating, revision } = section;
watch(revision, () => emit('changed'));

function proposedLabel({ defaultState }: Action): string | undefined {
  if (defaultState === undefined) {
    return undefined;
  }
  const { name, status } = proposedStateNow(props.states.records.value, defaultState);
  return stateLabel(name, status);
}

const columns = listColumns<Action>()([
  { key: 'name', label: textKey('web.states.name'), value: (action) => action.name, sortField: 'name', hideable: false,
    width: { min: 8, max: 18 } },
  // the picture stands before the name; its label is a column on demand (its order would be that of the English codes)
  { key: 'icon', label: textKey('web.states.action.icon'), value: (action) => t(enumKey('ActionIcon', action.icon)),
    hiddenByDefault: true },
  // the API cannot sort by the proposed state
  { key: 'defaultState', label: textKey('web.states.action.defaultState'), value: proposedLabel,
    width: { min: 5, max: 12 } },
  { key: 'usage', label: textKey('web.states.usage'), type: 'number', value: ({ usage }) => usage.total },
  { key: 'active', label: textKey('web.states.active'), type: 'boolean', value: (action) => action.active,
    sortField: 'active' },
]);

const menu = useRecordActions<Action>({
  chosen,
  section,
  isUsed: ({ usage }) => usage.total > 0,
  remove: deleteAction,
  activation: {
    inUseCode: 'ACTION_IN_USE',
    load: loadAction,
    save: (action, active) => updateAction(action.id,
      { ...actionBody(actionValues(action)), active, version: action.version }),
  },
});

const list = useListView({
  viewKey: 'states.actions',
  title: textKey('web.states.action.title'),
  search: textKey('web.states.search'),
  columns,
  rowKey: (action) => action.id,
  compact: true,
  defaultSort: { field: 'name', direction: 'asc' },
  isSelected: (action) => action.id === chosen.id.value,
  rowActions: menu.entries,
  showRowActions: () => props.canWrite,
  rowActionsDisabled: () => section.changes.busy.value,
  filters: {
    active: booleanFilter(textKey('web.states.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
  },
  load: (query, signal) => call(api.listActions({
    query: { ...pageParams(query), q: query.search || undefined, active: query.filters.active ?? undefined },
    signal, headers: listHeaders(query),
  })),
});
watch(() => [props.statesRevision, props.usesRevision], () => list.reload());
</script>

<template>
  <RecordSection :title="t('web.states.action.title')">
    <template v-if="canWrite" #actions>
      <UiButton icon="add" :label="t('web.states.action.new')" @click="creating = true" />
    </template>
    <ListAndPanel>
      <template #list>
        <RecordMessage :changes="section.changes" :actions="menu" />
        <DataTable :list="list">
          <template #cell-name="{ row, text }">
            <span class="action-name">
              <span class="action-name__icon" role="img" :title="t(enumKey('ActionIcon', row.icon))"
                :aria-label="t(enumKey('ActionIcon', row.icon))">
                <UiIcon :name="ACTION_ICON_NAMES[row.icon]" />
              </span>
              <RecordLink :chosen="chosen" :record-id="row.id">{{ text }}</RecordLink>
            </span>
          </template>
          <template #cell-defaultState="{ row }">
            <ProposedState v-if="row.defaultState !== undefined" :state="row.defaultState"
              :states="states.records.value" />
            <template v-else>–</template>
          </template>
        </DataTable>
        <PageNote>{{ t('web.states.action.deleteHint') }}</PageNote>
      </template>
      <template #panel>
        <ActionPanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel"
          :id-param="chosen.param.value" :can-write="canWrite" :states="states" :revision="revision + usesRevision"
          :changes="section.changes" :chosen-here="chosen.chosenHere.value" @changed="section.refresh()"
          @states-outdated="emit('statesOutdated')" />
        <PageNote v-else placeholder>{{ canWrite ? t('web.states.action.choose')
          : t('web.states.action.chooseToView') }}</PageNote>
        <PageNote>{{ t('web.states.action.explanation') }}</PageNote>
      </template>
    </ListAndPanel>
    <ActionCreateDialog v-if="canWrite" :open="creating" :states="states" @close="creating = false"
      @created="section.created" @states-outdated="emit('statesOutdated')" />
  </RecordSection>
</template>

<style scoped>
.action-name {
  display: flex;
  gap: var(--app-space-2);
  align-items: flex-start;
}

.action-name__icon {
  display: inline-flex;
  flex: none;
  padding: 0.125rem;
  border: 1px solid var(--app-border-strong);
  border-radius: 4px;
}
</style>
