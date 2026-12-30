<script setup lang="ts">
import { computed } from 'vue';
import type { ImportRunResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { UiBadge, UiProgress } from '@/shared/ui';
import CountsTable from './CountsTable.vue';
import { decided, STAGE_TONES, sumOf } from './runTexts';

/** W26.4, FM-IMP-5: the stages of a run, whichever the server names, with status and counts; one under way with its progress. */
const props = defineProps<{ run: ImportRunResponse }>();
const { t } = useText();
const format = useFormat();
const stages = computed(() => props.run.stages.map((stage) => ({ ...stage, sum: sumOf(stage.counts) })));
</script>

<template>
  <section v-for="stage in stages" :key="stage.stage" class="run-stage" :aria-labelledby="`run-stage-${stage.stage}`">
    <div class="run-stage__head">
      <h3 :id="`run-stage-${stage.stage}`" class="run-stage__title">{{ t(enumKey('ImportStageKey', stage.stage)) }}</h3>
      <UiBadge :tone="STAGE_TONES[stage.status]">{{ t(enumKey('ImportStageStatus', stage.status)) }}</UiBadge>
      <UiProgress v-if="stage.status === 'RUNNING' && stage.sum.read > 0" :value="decided(stage.sum)"
        :max="stage.sum.read" :label="t('web.import.progress.label')"
        :text="t('web.import.progress.text', [format.number(decided(stage.sum)), format.number(stage.sum.read)])" />
    </div>
    <CountsTable v-if="stage.sum.read > 0" :counts="stage.counts" :planned="false"
      :caption="t('web.import.count.caption', [t(enumKey('ImportStageKey', stage.stage))])" />
  </section>
</template>

<style scoped>
.run-stage {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  min-width: 0;
}

.run-stage__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
}

.run-stage__title {
  margin: 0;
  font-size: 1.125rem;
}
</style>
