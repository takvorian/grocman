<script setup lang="ts">
import { computed, nextTick, onMounted, ref, shallowRef, useTemplateRef, watch } from 'vue';
import { type ImportRunResponse } from '@/api';
import { usePreferencesStore } from '@/app/stores/preferences';
import { useReading } from '@/shared/composables/useReading';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { IMPORT_SCOPES } from '@/shared/i18n/dynamicKeys';
import { ReferenceFailure } from '@/shared/record';
import { SettingEntriesForm, useSettingEntries } from '@/shared/settings';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import type { ImportBehaviour, ImportScope } from './choices';
import ConnectionCheck from './ConnectionCheck.vue';
import CountsTable from './CountsTable.vue';
import { latestRun, useFollowedRun } from './followedRun';
import ImportChoices from './ImportChoices.vue';
import { useImportPreview } from './importPreview';
import ImportQuestions from './ImportQuestions.vue';
import { useImportStart } from './importStart';
import ImportStep from './ImportStep.vue';
import LostStart from './LostStart.vue';
import PreviewHints from './PreviewHints.vue';
import { useQuestionMessages } from './questionMessages';
import { ImportRoute } from './routeNames';
import RunProgress from './RunProgress.vue';
import RunReport from './RunReport.vue';
import { mayHaveSaved } from './runTexts';
import { SETTING_TEXTS } from './settingTexts';
import StartImport from './StartImport.vue';
import StartNote from './StartNote.vue';
import StepOverview from './StepOverview.vue';
import { headingIdOf, stepStates, STEPS } from './steps';

/**
 * W26.1 to W26.4: the import from Grocy as a guided flow. Its four steps stand one below the other and unlock one after
 * the other, so that settings, preview and answers stay in view while the next step is done; the overview above says where
 * the user is. A run belongs to the server: whoever opens the page while one goes on sees it.
 */
const ADDRESS = 'import.grocyAddress';
const API_KEY = 'import.grocyApiKey';
const [CONNECTION, PREVIEW, IMPORT, LOG] = STEPS;
const IMPORT_HEADING_ID = headingIdOf(IMPORT);
const PREVIEW_MESSAGE_ID = 'import-preview-refusal';

const { t } = useText();
const format = useFormat();
const messages = useStoredMessages();
const preferences = usePreferencesStore();

const settings = useSettingEntries({
  include: ({ key }) => key === ADDRESS || key === API_KEY,
  texts: SETTING_TEXTS,
  applied: (answer) => preferences.applySettings(answer),
});
const connectionGroups = computed(() => [
  { id: 'grocy', legend: t('web.import.connection.legend'), keys: [ADDRESS, API_KEY] },
]);
const entryOf = (key: string) => settings.entries.value.find(({ setting }) => setting.key === key)?.setting;
const isConfigured = computed(() => Boolean(entryOf(ADDRESS)?.value) && entryOf(API_KEY)?.stored === true);
/** Empty until the settings are there; from then on it changes with every save of the connection. */
const savedConnection = computed(() => settings.entries.value
  .map(({ setting }) => `${setting.key}:${setting.version ?? ''}`).join());
const isConnected = ref<boolean>();

const scope = ref<ImportScope[]>([...IMPORT_SCOPES]);
const behaviour = ref<ImportBehaviour>('UPDATE');

const importStep = useTemplateRef<InstanceType<typeof ImportStep>>('importStep');
const logStep = useTemplateRef<InstanceType<typeof ImportStep>>('logStep');

const followed = useFollowedRun(ended);
const questionMessages = useQuestionMessages();
/** The newest run known when the page last looked. */
const lastRun = shallowRef<ImportRunResponse>();

const preview = useImportPreview({
  request: () => ({ scope: [...scope.value], behaviour: behaviour.value }),
  savedState: () => savedConnection.value,
  messageId: PREVIEW_MESSAGE_ID,
  asking: () => starting.forgetRefusal(),
  arrived: ({ answer }) => {
    answers.take(answer.questions, answer.sourceAddress);
    questionMessages.clear();
    starting.forgetNote();
  },
});
const textLanguage = computed(() => (preview.foreign.value ? preview.shown.value?.language : undefined));

const starting = useImportStart({ preview, followed, lastRun, isSaving: () => settings.busy.value, focusOnRun });
const { answers } = starting;
const note = computed(() => (starting.note.value === undefined ? undefined : t(starting.note.value)));
const undecided = computed(() => (starting.undecided.value === undefined ? undefined : t(starting.undecided.value)));
/** Another administrator can change the saved address between preview and start; only the run says what was read. */
const otherAddress = computed(() => {
  const addresses = starting.otherAddress.value;
  return addresses === undefined ? undefined : t('web.import.start.otherAddress', [addresses.read, addresses.previewed]);
});

/** An import that starts has the answers of the preview shown: none is read over them. */
function readPreview(): void {
  if (!answers.form.busy.value) {
    void preview.read();
  }
}

async function focusOnRun(): Promise<void> {
  await nextTick();
  (followed.isRunning.value ? importStep : logStep).value?.focus();
}

/** What the page knew before a run is no longer true after it. */
function ended(run: ImportRunResponse): void {
  starting.runEnded(run);
  const origin = starting.originOf(run.id);
  if (origin === 'own' && (run.status === 'COMPLETED' || run.status === 'COMPLETED_WITH_WARNINGS')) {
    preview.clear();
    answers.clear();
    return;
  }
  if (origin === 'own') {
    answers.restore();
  }
  // what a run says of another Grocy is not about the records of this preview, whatever their names are
  if (origin !== 'other' && run.sourceAddress === preview.shown.value?.answer.sourceAddress) {
    questionMessages.follow(run.id, { sent: starting.answersOf(run.id), held: answers.shown() });
  }
  if (mayHaveSaved(run)) {
    preview.outdate();
  }
}

/** The run that is shown was watched to its end here, so its result is told; an older one is only linked. */
const opening = useReading((signal) => latestRun(signal));
watch(opening.value, (newest) => {
  if (starting.undecided.value !== undefined) {
    void starting.lookAgain(); // the runs can be read now, and only this look tells whose the newest one may be
    return;
  }
  lastRun.value = newest;
  if (newest?.status === 'RUNNING' && followed.run.value === undefined) {
    followed.show(newest);
  }
});
watch(followed.run, (run) => {
  lastRun.value = run ?? lastRun.value;
});
onMounted(() => Promise.all([settings.load(), opening.load()]));

const hasEnded = computed(() => followed.run.value !== undefined && !followed.isRunning.value);
const states = computed(() => stepStates({
  isConfigured: isConfigured.value, isRefused: isConnected.value === false, hasScope: scope.value.length > 0,
  hasPreview: preview.isCurrent.value, isRunning: followed.isRunning.value, hasEnded: hasEnded.value,
}));

const missingForConnection = computed(() => (settings.entries.value.length > 0 && !isConfigured.value
  ? t('web.import.missing.connection') : undefined));
const canPreview = computed(() => isConfigured.value && scope.value.length > 0 && !followed.isRunning.value);
const missingForPreview = computed(() => {
  if (followed.isRunning.value) {
    return t('web.import.missing.running');
  }
  return !isConfigured.value ? t('web.import.missing.settings')
    : scope.value.length === 0 ? t('web.import.missing.scope') : undefined;
});
const missingForImport = computed(() => {
  if (followed.isRunning.value || preview.isCurrent.value) {
    return undefined;
  }
  return preview.shown.value === undefined ? t('web.import.missing.preview') : t('web.import.missing.currentPreview');
});
const missingForLog = computed(() => (hasEnded.value ? undefined : t('web.import.missing.log')));
</script>

<template>
  <UiPageHeader :title="t('web.import.title')" />
  <div class="import-page">
    <p class="import-page__intro">{{ t('web.import.intro') }}</p>
    <StepOverview :states="states" />

    <ImportStep :step="CONNECTION" :state="states.connection" :missing="missingForConnection">
      <SettingEntriesForm :settings="settings" :legend="t('web.import.connection.legend')" :groups="connectionGroups">
        <template #after-grocy>
          <ConnectionCheck :unsaved="settings.dirty.value" :saved-state="savedConnection"
            @checked="(result) => { isConnected = result; }" />
        </template>
      </SettingEntriesForm>
      <ImportChoices v-model:scope="scope" v-model:behaviour="behaviour" />
    </ImportStep>

    <ImportStep :step="PREVIEW" :state="states.preview" :missing="missingForPreview">
      <template v-if="!followed.isRunning.value">
        <template v-if="canPreview">
          <p class="import-page__note">{{ t('web.import.preview.note') }}</p>
          <div>
            <UiButton :variant="preview.isCurrent.value ? 'secondary' : 'primary'" :busy="preview.busy.value"
              :blocked="answers.form.busy.value"
              :label="preview.shown.value === undefined ? t('web.import.preview.read') : t('web.import.preview.readAgain')"
              @click="readPreview" />
          </div>
        </template>
        <p v-if="preview.busy.value" class="import-page__note" role="status">{{ t('web.import.preview.reading') }}</p>
        <div v-if="preview.refusal.value !== undefined" :id="PREVIEW_MESSAGE_ID" tabindex="-1">
          <UiMessage>{{ messages.text(preview.refusal.value, TRY_AGAIN) }}</UiMessage>
        </div>
        <template v-if="preview.shown.value !== undefined">
          <UiMessage v-if="preview.outdated.value" tone="info" politeness="polite">
            {{ t('web.import.preview.outdated') }}
          </UiMessage>
          <UiMessage v-if="preview.foreign.value" tone="info" politeness="polite">
            {{ t('web.import.preview.foreign') }}
          </UiMessage>
          <p class="import-page__note">
            {{ t('web.import.preview.source', [preview.shown.value.answer.sourceAddress,
              preview.shown.value.answer.sourceVersion]) }}
          </p>
          <div v-for="stage in preview.shown.value.answer.stages" :key="stage.stage" class="import-page__stage">
            <h3>{{ t(enumKey('ImportStageKey', stage.stage)) }}</h3>
            <CountsTable :counts="stage.counts" planned
              :caption="t('web.import.count.plannedCaption', [t(enumKey('ImportStageKey', stage.stage))])" />
          </div>
          <UiMessage v-if="answers.removed.value > 0" tone="info" politeness="polite"
            :dismiss-label="t('web.settings.dismiss')" @dismiss="answers.removed.value = 0">
            {{ t('web.import.questions.removed', [format.number(answers.removed.value)]) }}
          </UiMessage>
          <p v-if="answers.asked.value.length > 0" class="import-page__note">{{ t('web.import.preview.basis') }}</p>
          <PreviewHints :hints="preview.shown.value.answer.hints"
            :omitted="preview.shown.value.answer.omittedHints ?? 0" :text-language="textLanguage" />
          <ImportQuestions :answers="answers" :hints="preview.shown.value.answer.hints"
            :messages="questionMessages" :text-language="textLanguage" />
        </template>
      </template>
    </ImportStep>

    <ImportStep ref="importStep" :step="IMPORT" :state="states.import" :missing="missingForImport">
      <StartNote v-if="!hasEnded || !starting.isAboutRun.value" :text="note" @dismiss="starting.forgetNote()" />
      <UiMessage v-if="followed.isRunning.value && otherAddress !== undefined" politeness="polite">
        {{ otherAddress }}
      </UiMessage>
      <ReferenceFailure v-if="followed.run.value === undefined && !starting.hasRead.value
        && !starting.isLooking.value && undecided === undefined"
        :list="opening" :text="t('web.import.progress.unknown')" :next-field="IMPORT_HEADING_ID" />
      <RunProgress v-if="followed.run.value !== undefined && followed.isRunning.value" :run="followed.run.value"
        :outdated="followed.outdated.value" />
      <LostStart v-else-if="undecided !== undefined" :text="undecided" :busy="starting.isLooking.value"
        @look="starting.lookAgain()" />
      <StartImport v-else-if="preview.shown.value !== undefined && preview.isCurrent.value"
        :preview="preview.shown.value" :answers="answers" :is-refusal-over="starting.isRefusalOver.value" :blocked="starting.isBlocked.value"
        @start="starting.start()" />
    </ImportStep>

    <ImportStep ref="logStep" :step="LOG" :state="states.log" :missing="missingForLog">
      <template v-if="followed.run.value !== undefined && hasEnded">
        <StartNote v-if="starting.isAboutRun.value" :text="note" @dismiss="starting.forgetNote()" />
        <UiMessage v-if="otherAddress !== undefined" politeness="polite">{{ otherAddress }}</UiMessage>
        <RunReport :run="followed.run.value" />
        <RouterLink :to="{ name: ImportRoute.RUN, params: { id: followed.run.value.id } }">
          {{ t('web.import.log.own') }}
        </RouterLink>
      </template>
      <RouterLink v-else-if="lastRun !== undefined && !followed.isRunning.value"
        :to="{ name: ImportRoute.RUN, params: { id: lastRun.id } }">
        {{ t('web.import.log.last', [format.dateTime(lastRun.startedAt),
          t(enumKey('ImportRunStatus', lastRun.status))]) }}
      </RouterLink>
      <RouterLink :to="{ name: ImportRoute.RUNS }">{{ t('web.import.log.all') }}</RouterLink>
    </ImportStep>
  </div>
</template>

<style scoped>
.import-page {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-5);
  min-width: 0;
}

.import-page__intro,
.import-page__note {
  max-width: 48rem;
  margin: 0;
}

.import-page__stage {
  min-width: 0;
}

.import-page__stage h3 {
  margin: 0 0 var(--app-space-2);
  font-size: 1.125rem;
}
</style>
