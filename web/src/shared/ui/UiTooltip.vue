<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue';
import { LAYER } from './layers';

/**
 * W00.9, Q-UX-1: the name of a button that shows only its icon, for the eye: under the mouse and with the keyboard's focus.
 * It stands inside that button (`tooltip` of `UiButton`), whose `aria-label` already says it, so screen readers do not get it
 * again. The Escape that takes it away is used up, so a dialog around it stays; a press takes it away as well; the mouse may move onto it.
 */
defineProps<{ text: string }>();
const place = useTemplateRef<HTMLElement>('place');
const hint = useTemplateRef<HTMLElement>('hint');
const shown = ref(false);
const position = ref({ left: '0px', top: '0px' });
/** A mouse that only crosses a row of buttons opens nothing. */
const OPEN_DELAY_MS = 300;
/** The way from the button onto the hint. */
const CLOSE_DELAY_MS = 150;
const GAP = 6;
const MARGIN = 4;
let anchor: HTMLElement | null = null;
let timer: ReturnType<typeof setTimeout> | undefined;

/** Below the button, above it where there is no room, and never beyond the edge of the window. */
function arrange(): void {
  if (anchor === null || hint.value === null) {
    return;
  }
  const button = anchor.getBoundingClientRect();
  const { width, height } = hint.value.getBoundingClientRect();
  const left = Math.min(button.left + (button.width - width) / 2, document.documentElement.clientWidth - width - MARGIN);
  const below = button.bottom + GAP;
  const top = below + height > window.innerHeight ? button.top - GAP - height : below;
  position.value = { left: `${Math.max(MARGIN, left)}px`, top: `${top}px` };
}

async function show(): Promise<void> {
  clearTimeout(timer);
  if (!shown.value) {
    shown.value = true;
    document.addEventListener('keydown', onKeydown, true);
    window.addEventListener('scroll', arrange, true); // also of the table around the button
    window.addEventListener('resize', arrange);
    await nextTick();
  }
  arrange();
}

function hide(): void {
  clearTimeout(timer);
  shown.value = false;
  document.removeEventListener('keydown', onKeydown, true);
  window.removeEventListener('scroll', arrange, true);
  window.removeEventListener('resize', arrange);
}

function later(action: () => unknown, delay: number): void {
  clearTimeout(timer);
  timer = setTimeout(() => void action(), delay);
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') {
    event.preventDefault();
    event.stopPropagation(); // here on its way down, before the dialog gets it
    hide();
  }
}

const hasKeyboardFocus = (): boolean => anchor?.matches(':focus-visible') === true;
const enter = (event: PointerEvent): void => {
  if (event.pointerType !== 'touch') {
    later(show, OPEN_DELAY_MS);
  }
};
const leave = (): void => later(() => {
  if (!hasKeyboardFocus()) {
    hide();
  }
}, CLOSE_DELAY_MS);
const focused = (): void => {
  if (hasKeyboardFocus()) {
    void show();
  }
};
const stay = (): void => clearTimeout(timer);

onMounted(() => {
  anchor = place.value?.closest('button') ?? null;
  anchor?.addEventListener('pointerenter', enter);
  anchor?.addEventListener('pointerleave', leave);
  anchor?.addEventListener('focus', focused);
  anchor?.addEventListener('blur', hide);
  anchor?.addEventListener('click', hide);
});
onBeforeUnmount(() => {
  hide();
  anchor?.removeEventListener('pointerenter', enter);
  anchor?.removeEventListener('pointerleave', leave);
  anchor?.removeEventListener('focus', focused);
  anchor?.removeEventListener('blur', hide);
  anchor?.removeEventListener('click', hide);
});
</script>

<template>
  <span ref="place" hidden />
  <Teleport to="body">
    <span v-if="shown" ref="hint" class="ui-tooltip" aria-hidden="true" :style="{ ...position, zIndex: LAYER.popups }"
      @pointerenter="stay" @pointerleave="leave">{{ text }}</span>
  </Teleport>
</template>

<style>
.ui-tooltip {
  position: fixed;
  max-width: min(20rem, calc(100vw - 0.5rem));
  padding: var(--app-space-1) var(--app-space-2);
  font-size: 0.8125rem;
  color: var(--app-surface);
  background: var(--app-text);
  border: 1px solid var(--app-surface);
  border-radius: var(--app-radius);
}
</style>
