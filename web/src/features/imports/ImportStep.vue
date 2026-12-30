<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import { useText } from '@/shared/i18n';
import { UiBadge } from '@/shared/ui';
import { headingIdOf, STEP_STATES, STEP_TITLES, STEPS, type StepName, type StepState } from './steps';

/**
 * W26.1: one step of the import as a section of the page: its number, how it stands and, as long as it cannot be done,
 * what is missing. Its heading takes the focus when the page moves on to it, and when a control in it goes.
 */
const props = defineProps<{
  step: StepName;
  state: StepState;
  /** What the step still waits for. */
  missing?: string | undefined;
}>();
const { t } = useText();
const heading = useTemplateRef<HTMLElement>('heading');
const headingId = computed(() => headingIdOf(props.step));
const title = computed(() => t('web.import.step.title', [STEPS.indexOf(props.step) + 1, t(STEP_TITLES[props.step])]));
defineExpose({ focus: () => heading.value?.focus() });
</script>

<template>
  <section class="import-step" :class="`import-step--${state}`" :aria-labelledby="headingId" data-focus-home
    tabindex="-1">
    <div class="import-step__head">
      <h2 :id="headingId" ref="heading" tabindex="-1" class="import-step__title">{{ title }}</h2>
      <UiBadge :tone="state === 'current' ? 'accent' : state === 'done' ? 'neutral' : 'muted'">
        {{ t(STEP_STATES[state]) }}
      </UiBadge>
    </div>
    <p v-if="missing !== undefined" class="import-step__missing">{{ missing }}</p>
    <slot />
  </section>
</template>

<style scoped>
.import-step {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
  padding-top: var(--app-space-4);
  border-top: 1px solid var(--app-border);
}

.import-step__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-3);
}

.import-step__title {
  margin: 0;
  font-size: 1.25rem;
}

.import-step--waiting .import-step__title,
.import-step__missing {
  color: var(--app-text-muted);
}

.import-step__missing {
  margin: 0;
}
</style>
