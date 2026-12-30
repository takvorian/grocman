<script setup lang="ts">
import { computed } from 'vue';
import type { ImportRunResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiMessage } from '@/shared/ui';
import RunMessages from './RunMessages.vue';
import RunStages from './RunStages.vue';
import { RESULT_TEXTS } from './runTexts';

/** W26.4, FM-IMP-5: a run that has ended: how, what the user can do now, the counts and the messages. */
const props = defineProps<{ run: ImportRunResponse }>();
const { t } = useText();
const format = useFormat();
const isFailure = computed(() => props.run.status === 'FAILED' || props.run.status === 'INTERRUPTED');
</script>

<template>
  <div class="run-report">
    <UiMessage v-if="run.status !== 'RUNNING'" :tone="isFailure ? 'error' : 'info'"
      :politeness="isFailure ? 'assertive' : 'polite'">
      {{ t(RESULT_TEXTS[run.status]) }}
      {{ t('web.import.result.numbers', [format.number(run.warnings), format.number(run.errors)]) }}
    </UiMessage>
    <RunStages :run="run" />
    <RunMessages :key="run.id" :run-id="run.id" />
  </div>
</template>

<style scoped>
.run-report {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}
</style>
