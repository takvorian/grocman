<script setup lang="ts">
import { computed, onMounted } from 'vue';
import { useRoute } from 'vue-router';
import { api, call } from '@/api';
import { useRecordTitle } from '@/shared/composables/pageState';
import { RecordUnavailable, useRoutedRecord } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText, type TextKey } from '@/shared/i18n';
import { UiPageHeader } from '@/shared/ui';
import { useFollowedRun } from './followedRun';
import { ImportRoute } from './routeNames';
import RunProgress from './RunProgress.vue';
import RunReport from './RunReport.vue';
import { scopeText } from './runTexts';

/** FM-IMP-5, W26.4: the log of one run; one that is still going on is followed as on the page of the import. */
const { t } = useText();
const format = useFormat();
const route = useRoute();
const followed = useFollowedRun();
const run = followed.run;
const record = useRoutedRecord({ idParam: route.params.id, reload: load });

async function load(): Promise<void> {
  followed.show(await record.load(() => call(api.getImportRun({ path: { id: record.id } }))));
}
onMounted(load);

const title = computed(() => (run.value === undefined ? undefined
  : t('web.import.run.title', [format.dateTime(run.value.startedAt)])));
useRecordTitle(() => title.value);

const facts = computed(() => {
  if (run.value === undefined) {
    return [];
  }
  const { source, sourceAddress, sourceVersion, scope, behaviour, startedBy, finishedAt, status } = run.value;
  const all: { label: TextKey; value: string | undefined }[] = [
    { label: textKey('web.import.runs.status'), value: t(enumKey('ImportRunStatus', status)) },
    { label: textKey('web.import.runs.startedBy'), value: startedBy?.name },
    { label: textKey('web.import.run.finishedAt'), value: finishedAt && format.dateTime(finishedAt) },
    { label: textKey('web.import.runs.source'), value: [t(enumKey('ImportSource', source)), sourceVersion]
      .filter((part) => part !== undefined).join(' ') },
    { label: textKey('web.import.runs.address'), value: sourceAddress },
    { label: textKey('web.import.scope.label'), value: scopeText(scope, t) },
    { label: textKey('web.import.behaviour.label'), value: t(enumKey('ImportBehaviour', behaviour)) },
  ];
  return all.filter(({ value }) => value !== undefined);
});
</script>

<template>
  <RecordUnavailable v-if="record.unavailable.value" :record="record" :to="{ name: ImportRoute.RUNS }" />
  <template v-else>
    <UiPageHeader :title="title ?? t('web.import.run.page')" />
    <p v-if="run === undefined" role="status">{{ t('web.import.run.loading') }}</p>
    <div v-else class="import-run">
      <RouterLink :to="{ name: ImportRoute.RUNS }">{{ t('web.import.log.all') }}</RouterLink>
      <dl class="import-run__facts">
        <template v-for="fact in facts" :key="fact.label">
          <dt>{{ t(fact.label) }}</dt>
          <dd>{{ fact.value }}</dd>
        </template>
      </dl>
      <h2 class="import-run__heading">{{ t('web.import.run.result') }}</h2>
      <RunProgress v-if="followed.isRunning.value" :run="run" :outdated="followed.outdated.value" />
      <RunReport v-else :run="run" />
    </div>
  </template>
</template>

<style scoped>
.import-run {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: var(--app-space-4);
  min-width: 0;
}

.import-run__facts {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: var(--app-space-2) var(--app-space-4);
  max-width: 48rem;
  margin: 0;
}

.import-run__facts dt {
  color: var(--app-text-muted);
}

.import-run__facts dd {
  margin: 0;
  overflow-wrap: anywhere;
}

.import-run__heading {
  margin: 0;
  font-size: 1.25rem;
}
</style>
