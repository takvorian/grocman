<script setup lang="ts">
import { nextTick, onBeforeUnmount, useTemplateRef } from 'vue';
import { usePassedAttributes } from './passedAttributes';
import Message from 'openvue/message';
import { rememberFocus } from '@/shared/composables/focusReturn';
import UiButton from './UiButton.vue';

/** How a message is meant: a failure or a hint. */
export type MessageTone = 'error' | 'info';

/**
 * A message in a frame (D10), announced to screen readers: by default at once (`assertive`, an alert); a message that
 * reports a state rather than a failure (M1-W0 (5): "waiting for the save") passes `politeness="polite"` and is
 * a status read when the screen reader is idle. With `dismissLabel` it has a close button (its accessible name) and
 * emits `dismiss`; the message goes with its focused button, so the focus returns to where the user came from (after a
 * refused action usually its control), else as `rememberFocus` says, never to `body` (Q-UX-1). When the page takes the message
 * away while it has the focus, such as a scan that puts another one in its place, it goes on in the part of the page around it.
 */
const props = withDefaults(
  defineProps<{ tone?: MessageTone; dismissLabel?: string; politeness?: 'polite' | 'assertive' }>(),
  { tone: 'error', dismissLabel: undefined, politeness: 'assertive' });
/** OpenVue's message is always an assertive alert; a polite one becomes a status through its root's attributes. */
const POLITE_ROOT = { root: { role: 'status', 'aria-live': 'polite' } };
const emit = defineEmits<{ dismiss: [] }>();
const content = useTemplateRef<HTMLElement>('content');
/** What had the focus before it came into the message. */
let cameFrom: HTMLElement | null = null;

function entered(event: FocusEvent): void {
  const before = event.relatedTarget;
  if (!(before instanceof Node && content.value?.contains(before) === true)) {
    cameFrom = before instanceof HTMLElement ? before : null;
  }
}

function dismiss(): void {
  const restoreFocus = rememberFocus(cameFrom);
  emit('dismiss');
  void restoreFocus();
}

/**
 * What the message stands in, up to its dialog or the content of the page. One that stands in the content of the page itself has
 * nothing around it but the page, which is known by its heading.
 */
function surroundings(message: HTMLElement): Element[] {
  const around: Element[] = [];
  let element = message.closest('.ui-message')?.parentElement ?? null;
  for (; element !== null && !element.matches('main, [role="dialog"]'); element = element.parentElement) {
    around.push(element);
  }
  return around.length > 0 ? around : [...element?.querySelectorAll('h1') ?? []];
}

onBeforeUnmount(() => {
  const message = content.value;
  if (message?.contains(document.activeElement) !== true) {
    return;
  }
  const restoreFocus = rememberFocus();
  const around = surroundings(message);
  void nextTick(() => { // a page or dialog that goes as a whole knows itself where the focus goes
    if (around.some(({ isConnected }) => isConnected)) {
      void restoreFocus();
    }
  });
});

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
    <span ref="content" class="ui-message__content" @focusin="entered">
      <span class="ui-message__text"><slot /></span>
      <UiButton
        v-if="props.dismissLabel !== undefined"
        icon="close"
        variant="quiet"
        :aria-label="props.dismissLabel"
        @click="dismiss"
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
