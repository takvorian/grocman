<script setup lang="ts">
import { computed, nextTick, onMounted, ref, shallowRef, useTemplateRef, watch } from 'vue';
import { api, call, isApiError, requestTimeout, type ImportAnswerRequest, type ImportRunResponse } from '@/api';
import { usePreferencesStore } from '@/app/stores/preferences';
import { confirm } from '@/shared/composables/confirmation';
import { isAnswerLost, readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import { useReading } from '@/shared/composables/useReading';
import { TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText, type TextKey } from '@/shared/i18n';
import { IMPORT_SCOPES } from '@/shared/i18n/dynamicKeys';
import { ReferenceFailure } from '@/shared/record';
import { SettingEntriesForm, useSettingEntries } from '@/shared/settings';
import { UiButton, UiMessage, UiPageHeader } from '@/shared/ui';
import { useAnswers } from './answers';
import type { ImportBehaviour, ImportScope } from './choices';
import ConnectionCheck from './ConnectionCheck.vue';
import CountsTable from './CountsTable.vue';
import { latestRun, useFollowedRun } from './followedRun';
import ImportChoices from './ImportChoices.vue';
import { useImportPreview } from './importPreview';
import ImportQuestions from './ImportQuestions.vue';
import ImportStep from './ImportStep.vue';
import PreviewHints from './PreviewHints.vue';
import { useQuestionMessages } from './questionMessages';
import { ImportRoute } from './routeNames';
import RunProgress from './RunProgress.vue';
import RunReport from './RunReport.vue';
import { sumOf } from './runTexts';
import { SETTING_TEXTS } from './settingTexts';
import StartImport from './StartImport.vue';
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
/** Another run is going on: only one does at a time. */
const IMPORT_RUNNING = 'IMPORT_RUNNING';
/** The server answers as soon as the run is noted down. */
const START_TIMEOUT_MS = 60_000;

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
/** The run this page has started, and one that may be: the answer to its start was lost. */
const ownRunId = ref<number>();
const isStartLost = ref(false);
/** The newest run known when the page last looked. */
const lastRun = shallowRef<ImportRunResponse>();
/** Why the page shows a run instead of having started one. */
const startNote = ref<TextKey>();

const preview = useImportPreview({
  request: () => ({ scope: [...scope.value], behaviour: behaviour.value }),
  savedState: () => savedConnection.value,
  messageId: PREVIEW_MESSAGE_ID,
  arrived: ({ answer }) => {
    answers.take(answer.questions);
    questionMessages.follow(undefined);
  },
});
const isPreviewCurrent = computed(() => preview.shown.value !== undefined && !preview.outdated.value);
const textLanguage = computed(() => (preview.foreign.value ? preview.shown.value?.language : undefined));

const answers = useAnswers<ImportRunResponse>({
  ready: () => {
    const { created, updated } = sumOf(preview.shown.value?.answer.stages.flatMap(({ counts }) => counts) ?? []);
    return confirm({
      title: textKey('web.import.start.title'), message: textKey('web.import.start.question'),
      args: [{ number: created }, { number: updated }, { key: enumKey('ImportBehaviour', behaviour.value) }],
      confirm: textKey('web.import.start.button'), cancel: textKey('web.import.start.cancel'),
    });
  },
  start: send,
  failureText: (error) => (isAnswerLost(error) ? textKey('web.import.start.lost') : undefined),
});

/** A 409 and a lost answer are followed by a look at the newest run (`start`). */
const failedStart = shallowRef<unknown>();
async function send(given: ImportAnswerRequest[]): Promise<ImportRunResponse> {
  failedStart.value = undefined;
  const { request } = preview.shown.value ?? { request: { scope: [...scope.value], behaviour: behaviour.value } };
  try {
    return await call(api.runGrocyImport({ body: { ...request, answers: given }, headers: requestTimeout(START_TIMEOUT_MS) }));
  } catch (error) {
    failedStart.value = error;
    throw error;
  }
}

async function start(): Promise<void> {
  startNote.value = undefined;
  failedStart.value = undefined;
  const run = await answers.form.submit();
  if (run !== undefined) {
    ownRunId.value = run.id;
    isStartLost.value = false;
    followed.show(run);
    await focusOnRun();
  } else if (isApiError(failedStart.value, IMPORT_RUNNING)) {
    await lookForRun(false);
  } else if (isAnswerLost(failedStart.value)) {
    readAgainAfterLostAnswer(failedStart.value, () => lookForRun(true));
  }
}

/** Shows the newest run if it goes on or was not there before. */
async function lookForRun(isLost: boolean): Promise<void> {
  const newest = await latestRun();
  if (newest !== undefined && (newest.status === 'RUNNING' || newest.id !== lastRun.value?.id)) {
    startNote.value = isLost ? textKey('web.import.start.found') : textKey('web.import.start.other');
    isStartLost.value = isLost;
    followed.show(newest);
    await focusOnRun();
  }
}

async function focusOnRun(): Promise<void> {
  await nextTick();
  (followed.isRunning.value ? importStep : logStep).value?.focus();
}

/** What the page knew before a run is no longer true after it. */
function ended(run: ImportRunResponse): void {
  const isOwn = run.id === ownRunId.value;
  const hasSaved = run.stages.some(({ status }) => status === 'COMPLETED');
  if (isOwn && (run.status === 'COMPLETED' || run.status === 'COMPLETED_WITH_WARNINGS')) {
    preview.clear();
    answers.clear();
    return;
  }
  if (isOwn) {
    answers.restore();
  }
  if (isOwn || isStartLost.value) {
    questionMessages.follow(run.id);
  }
  if (!isOwn || hasSaved) {
    preview.outdate();
  }
}

/** The run that is shown was watched to its end here, so its result is told; an older one is only linked. */
const opening = useReading((signal) => latestRun(signal));
watch(opening.value, (newest) => {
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
  hasPreview: isPreviewCurrent.value, isRunning: followed.isRunning.value, hasEnded: hasEnded.value,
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
  if (followed.isRunning.value || isPreviewCurrent.value) {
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
            <UiButton :variant="isPreviewCurrent ? 'secondary' : 'primary'" :busy="preview.busy.value"
              :blocked="answers.form.busy.value"
              :label="preview.shown.value === undefined ? t('web.import.preview.read') : t('web.import.preview.readAgain')"
              @click="preview.read()" />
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
          <p v-if="answers.asked.value.length > 0" class="import-page__note">{{ t('web.import.preview.basis') }}</p>
          <PreviewHints :hints="preview.shown.value.answer.hints"
            :omitted="preview.shown.value.answer.omittedHints ?? 0" :text-language="textLanguage" />
          <ImportQuestions :answers="answers" :hints="preview.shown.value.answer.hints"
            :messages="questionMessages.messages.value" :text-language="textLanguage" />
        </template>
      </template>
    </ImportStep>

    <ImportStep ref="importStep" :step="IMPORT" :state="states.import" :missing="missingForImport">
      <UiMessage v-if="startNote !== undefined" tone="info" politeness="polite"
        :dismiss-label="t('web.settings.dismiss')" @dismiss="startNote = undefined">
        {{ t(startNote) }}
      </UiMessage>
      <ReferenceFailure :list="opening" :text="t('web.import.progress.unknown')" :next-field="IMPORT_HEADING_ID" />
      <RunProgress v-if="followed.run.value !== undefined && followed.isRunning.value" :run="followed.run.value"
        :outdated="followed.outdated.value" />
      <StartImport v-else-if="preview.shown.value !== undefined && isPreviewCurrent" :preview="preview.shown.value"
        :answers="answers" :blocked="preview.busy.value" @start="start" />
    </ImportStep>

    <ImportStep ref="logStep" :step="LOG" :state="states.log" :missing="missingForLog">
      <template v-if="followed.run.value !== undefined && hasEnded">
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
