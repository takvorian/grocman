<script setup lang="ts">
import { computed, ref } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { enumKey, useText } from '@/shared/i18n';
import { useReferenceList } from '@/shared/record';
import { UiMessage, UiPageHeader } from '@/shared/ui';
import ActionsSection from './ActionsSection.vue';
import { loadAllStates } from './statesApi';
import StatesSection from './StatesSection.vue';

/**
 * W09.1: the states and below them the actions. They name and count each other, so a change of one list is read by the
 * other, too. Everything that changes them needs MASTERDATA_WRITE (Q-SEC-7: it is absent).
 */
const { t } = useText();
const session = useSessionStore();
const canWrite = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const states = useReferenceList(loadAllStates);
const statesRevision = ref(0);
const outsideRevision = ref(0);

function statesChanged(): Promise<void> {
  statesRevision.value += 1;
  return states.refresh();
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
      @changed="outsideRevision += 1" @states-outdated="statesOutdated" />
  </div>
</template>

<style scoped>
.states {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-6);
}
</style>
