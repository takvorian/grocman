<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';

/**
 * How a badge is meant: `neutral` (a plain state, "default"), `accent` (something set on purpose, "changed",
 * "default language"), `warning` (something to look at, "missing"), `muted` (switched off, "inactive").
 */
export type BadgeTone = 'neutral' | 'accent' | 'warning' | 'muted';

/** A small label for a state (D10, W25.2): plain text in a coloured frame; the colour is never the only signal. */
withDefaults(defineProps<{ tone?: BadgeTone }>(), { tone: 'neutral' });
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <span v-bind="passed" class="ui-badge" :class="`ui-badge--${tone}`"><slot /></span>
</template>

<style>
.ui-badge {
  display: inline-block;
  padding: 0 var(--app-space-2);
  font-size: 0.75rem;
  font-weight: 600;
  line-height: 1.5;
  white-space: nowrap;
  border: 1px solid var(--app-border);
  border-radius: 999px;
  background: var(--app-background);
  color: var(--app-text);
}

.ui-badge--accent {
  border-color: var(--app-selected);
  color: var(--app-link);
}

.ui-badge--warning {
  border-color: var(--app-error);
  color: var(--app-error);
}

.ui-badge--muted {
  color: var(--app-text-muted);
  border-style: dashed;
}
</style>
