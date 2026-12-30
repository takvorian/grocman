<script setup lang="ts">
import type { ImportRunResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';
import RunStages from './RunStages.vue';

/** W26.4: a run that is under way, whoever started it, on the page of the import and on its own. */
defineProps<{
  run: ImportRunResponse;
  /** The state could not be read again. */
  outdated: boolean;
}>();
const { t } = useText();
const format = useFormat();
</script>

<template>
  <div class="run-progress">
    <p role="status">
      {{ run.startedBy === undefined ? t('web.import.progress.running', [format.dateTime(run.startedAt)])
        : t('web.import.progress.runningBy', [format.dateTime(run.startedAt), run.startedBy.name]) }}
      {{ t('web.import.progress.goesOn') }}
    </p>
    <UiMessage v-if="outdated" politeness="polite">{{ t('web.import.progress.outdated') }}</UiMessage>
    <RunStages :run="run" />
  </div>
</template>

<style scoped>
.run-progress {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

.run-progress p {
  margin: 0;
}
</style>
