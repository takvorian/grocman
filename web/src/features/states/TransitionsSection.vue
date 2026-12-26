<script setup lang="ts">
import { nextTick, shallowRef, useTemplateRef, watch } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useText } from '@/shared/i18n';
import {
  ListAndPanel, PageNote, RecordLink, RecordMessage, RecordSection, useChosenRecord, useRecordEditing, useRecordSection,
  type RecordPanelHandle,
} from '@/shared/record';
import {
  deleteTransition, TransitionCopyDialog, TransitionList, useTransitionText, type Transition, type TransitionLists,
} from '@/shared/transitions';
import { UiButton, UiMessage, type MenuEntry } from '@/shared/ui';
import TransitionCreateDialog from './TransitionCreateDialog.vue';
import TransitionPanel from './TransitionPanel.vue';
import { named, type NamedTransition } from './transitionRecords';

/** W09.2, W09.3, FM-ST-1: what an action makes of a product, with the chosen state change beside the list. */
const props = defineProps<{
  canWrite: boolean;
  lists: TransitionLists;
  /** Counts the changes of the states and the actions: the state changes name them. */
  outsideRevision: number;
}>();
/** `changed`: they count as uses. `outdated`: the server knows newer states, actions, products or locations. */
const emit = defineEmits<{ changed: []; outdated: [] }>();
const { t } = useText();
const LIST = { viewKey: 'states.transitions' };
const text = useTransitionText();
const chosen = useChosenRecord('actionsStates', 'transition',
  useTemplateRef<RecordPanelHandle<NamedTransition>>('panel'), { yieldsTo: ['state', 'action'] });
const table = useTemplateRef<{ reload(options?: { toFirstPage?: boolean }): Promise<void> }>('table');
const section = useRecordSection<NamedTransition>({ chosen,
  reload: (options) => table.value?.reload(options) ?? Promise.resolve() });
const { creating, revision, changes } = section;
watch(revision, () => emit('changed'));
watch(() => props.outsideRevision, () => table.value?.reload());

/** The menus are blocked while the list is read: the one the dialog was opened from takes the focus back (Q-UX-1). */
const copying = useRecordEditing<Transition>(async () => {
  await nextTick(); // the dialog has closed
  await keepingFocus(section.refresh);
});
/** The products that got a copy last. */
const copiedTo = shallowRef<readonly string[]>([]);
function copyFrom(transition: Transition): void {
  copiedTo.value = [];
  copying.open(transition);
}
async function copied(names: readonly string[]): Promise<void> {
  copiedTo.value = names;
  await copying.saved();
}

function actions(transition: Transition): MenuEntry[] {
  return [
    { kind: 'action', id: 'copy', label: t('web.states.transition.copy.action'), select: () => copyFrom(transition) },
    { kind: 'separator', id: 'separator' },
    { kind: 'action', id: 'delete', label: t('web.record.delete'), icon: 'delete', select: () => void changes.remove({
      name: text.name(transition), version: transition.version,
      send: (headers) => deleteTransition(transition.id, headers),
      done: async () => {
        // the panel goes first: nothing asks about its input or reads the record again
        await chosen.dropDeleted(transition.id);
        await section.refresh();
      },
      refresh: section.refresh,
    }) },
  ];
}
</script>

<template>
  <RecordSection :title="t('web.states.transition.title')">
    <template v-if="canWrite" #actions>
      <UiButton icon="add" :label="t('web.states.transition.new')" @click="creating = true" />
    </template>
    <ListAndPanel>
      <template #list>
        <RecordMessage :changes="changes" />
        <UiMessage v-if="copying.gone.value" :dismiss-label="t('web.list.dismiss')" @dismiss="copying.dismiss()">
          {{ t('web.states.transition.notFound') }}
        </UiMessage>
        <UiMessage v-if="copiedTo.length > 0" tone="info" politeness="polite" :dismiss-label="t('web.list.dismiss')"
          @dismiss="copiedTo = []">
          {{ t('web.states.transition.copy.done', [copiedTo.join(', ')]) }}
        </UiMessage>
        <TransitionList ref="table" v-bind="LIST" :lists="lists" :selected-id="chosen.id.value"
          :can-write="canWrite" :busy="changes.busy.value" :actions="actions">
          <template #product="{ transition, text: product }">
            <RecordLink :chosen="chosen" :record-id="transition.id">{{ product }}</RecordLink>
          </template>
        </TransitionList>
      </template>
      <template #panel>
        <TransitionPanel v-if="chosen.param.value !== undefined" :key="chosen.param.value" ref="panel"
          :id-param="chosen.param.value" :can-write="canWrite" :lists="lists" :revision="revision + outsideRevision"
          :changes="changes" :chosen-here="chosen.chosenHere.value" @changed="section.refresh()"
          @outdated="emit('outdated')" @copy="copyFrom" />
        <PageNote v-else placeholder>{{ canWrite ? t('web.states.transition.choose')
          : t('web.states.transition.chooseToView') }}</PageNote>
        <PageNote>{{ t('web.states.transition.explanation') }}</PageNote>
      </template>
    </ListAndPanel>
    <TransitionCreateDialog v-if="canWrite" :open="creating" :lists="lists" @close="creating = false"
      @created="(transition, save) => section.created(named(transition), save)" @outdated="emit('outdated')" />
    <TransitionCopyDialog v-if="copying.entry.value !== undefined" :key="copying.opening.value"
      :transition="copying.entry.value" :lists="lists" @close="copying.close()" @copied="copied"
      @changed="section.refresh()" @gone="copying.deleted()" />
  </RecordSection>
</template>
