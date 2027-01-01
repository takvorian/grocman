<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiBadge } from '@/shared/ui';
import { STEP_STATES, STEP_TITLES, STEPS, type StepName, type StepState } from './steps';

/** W26.1: the way of an import at a glance, and where the user is on it. */
defineProps<{ states: Readonly<Record<StepName, StepState>> }>();
const { t } = useText();
</script>

<template>
  <ol class="step-overview" :aria-label="t('web.import.steps')">
    <li v-for="(step, index) in STEPS" :key="step" class="step-overview__step"
      :aria-current="states[step] === 'current' ? 'step' : undefined">
      <span>{{ t('web.import.step.title', [index + 1, t(STEP_TITLES[step])]) }}</span>
      <UiBadge :tone="states[step] === 'current' ? 'accent' : states[step] === 'done' ? 'neutral' : 'muted'">
        {{ t(STEP_STATES[states[step]]) }}
      </UiBadge>
    </li>
  </ol>
</template>

<style scoped>
.step-overview {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2) var(--app-space-5);
  margin: 0;
  padding: 0;
  list-style: none;
}

.step-overview__step {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
}

.step-overview__step[aria-current] {
  font-weight: 600;
}
</style>
