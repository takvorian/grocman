<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';

/**
 * A progress bar with its value as text beside it (D10, W25.3): the browser's own `<progress>`, named by `label`;
 * `text` is the formatted value ("12 %"), so the bar is never the only signal.
 */
defineProps<{ value: number; max?: number; label: string; text: string }>();
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <span v-bind="passed" class="ui-progress">
    <progress class="ui-progress__bar" :value="value" :max="max ?? 100" :aria-label="label">{{ text }}</progress>
    <span class="ui-progress__text" aria-hidden="true">{{ text }}</span>
  </span>
</template>

<style>
.ui-progress {
  display: inline-flex;
  align-items: center;
  gap: var(--app-space-2);
  white-space: nowrap;
}

.ui-progress__bar {
  width: 6rem;
  height: 0.5rem;
  accent-color: var(--app-selected);
}

.ui-progress__text {
  font-variant-numeric: tabular-nums;
}
</style>
