<script setup lang="ts">
import { computed, ref } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { enumKey, useText } from '@/shared/i18n';
import { useReferenceList } from '@/shared/record';
import { useTransitionLists } from '@/shared/transitions';
import { UiMessage, UiPageHeader } from '@/shared/ui';
import ActionsSection from './ActionsSection.vue';
import { loadAllStates } from './statesApi';
import StatesSection from './StatesSection.vue';
import TransitionsSection from './TransitionsSection.vue';

/**
 * W09: the states, below them the actions and the state changes of the products. They name and count each other, so a
 * change of one list is read by the others, too. Everything that changes them needs MASTERDATA_WRITE (Q-SEC-7: it is
 * absent).
 */
const { t } = useText();
const session = useSessionStore();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const states = useReferenceList(loadAllStates);
const lists = useTransitionLists(states);
const statesRevision = ref(0);
const actionsRevision = ref(0);
/** Counts the reasons to read the uses of the actions again. */
const usesRevision = ref(0);
const outsideRevision = ref(0);

function statesChanged(): Promise<void> {
  statesRevision.value += 1;
  return states.refresh();
}

function actionsChanged(): Promise<void> {
  outsideRevision.value += 1;
  actionsRevision.value += 1;
  return lists.actions.refresh();
}

/** The state changes use states and actions; or a refused one shows that someone else changed these. */
function usesChanged(): void {
  outsideRevision.value += 1;
  usesRevision.value += 1;
}

/** Someone else changed the states: their list and the choices are read again. */
function statesOutdated(): Promise<void> {
  outsideRevision.value += 1;
  return states.refresh();
}
</script>

<template>
  <UiPageHeader :title="t('web.nav.actionsStates')" />
  <div class="states">
    <UiMessage v-if="!canWrite" tone="info">
      {{ t('web.states.readOnly', [t(enumKey('Permission', 'MASTERDATA_WRITE'))]) }}
    </UiMessage>
    <StatesSection :can-write="canWrite" :outside-revision="outsideRevision" @changed="statesChanged" />
    <ActionsSection :can-write="canWrite" :states="states" :states-revision="statesRevision"
      :uses-revision="usesRevision" @changed="actionsChanged" @states-outdated="statesOutdated" />
    <TransitionsSection :can-write="canWrite" :lists="lists" :outside-revision="statesRevision + actionsRevision"
      @changed="usesChanged" @outdated="usesChanged" />
  </div>
</template>

<style scoped>
.states {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-6);
}
</style>
