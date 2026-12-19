<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import Message from 'openvue/message';
import UiButton from './UiButton.vue';

/** How a message is meant: a failure or a hint. */
export type MessageTone = 'error' | 'info';

/**
 * A message in a frame (D10), announced to screen readers. With `dismissLabel` it has a close button (its accessible
 * name) and emits `dismiss`.
 */
const props = withDefaults(defineProps<{ tone?: MessageTone; dismissLabel?: string }>(),
  { tone: 'error', dismissLabel: undefined });
const emit = defineEmits<{ dismiss: [] }>();
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <Message v-bind="passed" class="ui-message" :severity="props.tone === 'error' ? 'error' : 'info'">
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
