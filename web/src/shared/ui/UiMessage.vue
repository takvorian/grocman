<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import Message from 'openvue/message';
import UiButton from './UiButton.vue';

/** How a message is meant: a failure or a hint. */
export type MessageTone = 'error' | 'info';

/**
 * A message in a frame (D10), announced to screen readers: by default at once (`assertive`, an alert); a message that
 * reports a state rather than a failure (M1-W0 (5): "waiting for the save") passes `politeness="polite"` and is
 * a status read when the screen reader is idle. With `dismissLabel` it has a close button (its accessible name) and
 * emits `dismiss`.
 */
const props = withDefaults(
  defineProps<{ tone?: MessageTone; dismissLabel?: string; politeness?: 'polite' | 'assertive' }>(),
  { tone: 'error', dismissLabel: undefined, politeness: 'assertive' });
/** OpenVue's message is always an assertive alert; a polite one becomes a status through its root's attributes. */
const POLITE_ROOT = { root: { role: 'status', 'aria-live': 'polite' } };
const emit = defineEmits<{ dismiss: [] }>();
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <Message
    v-bind="passed"
    class="ui-message"
    :severity="props.tone === 'error' ? 'error' : 'info'"
    :pt="props.politeness === 'polite' ? POLITE_ROOT : undefined"
  >
    <span class="ui-message__content">
      <span class="ui-message__text"><slot /></span>
      <UiButton
        v-if="props.dismissLabel !== undefined"
        icon="close"
        variant="quiet"
        :aria-label="props.dismissLabel"
        @click="emit('dismiss')"
      />
    </span>
  </Message>
</template>

<style>
.ui-message__content {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
}

.ui-message__text {
  flex: 1 1 auto;
}
</style>
