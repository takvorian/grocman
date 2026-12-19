<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';

/**
 * A panel sliding in from the left over the page (D10, Q-UX-1: the navigation below 1,024 px), a modal dialog:
 * focus moves into it and stays there, the page behind is inert, Escape and the mask close it, and on closing the
 * focus returns to the element that opened it. N3: it closes itself when `closeWhen` (a media query, e.g. the desktop
 * layout) starts to match, and the focus goes to the element `fallbackFocusId` when the opener cannot take it.
 */
const props = defineProps<{ id: string; open: boolean; label: string; closeWhen: string; fallbackFocusId: string }>();
const emit = defineEmits<{ close: [] }>();
const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), '
  + 'textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';
const INERT = 'inert';

const root = ref<HTMLElement | null>(null);
const panel = ref<HTMLElement | null>(null);
let opener: HTMLElement | null = null;
let madeInert: Element[] = [];

function focusables(): HTMLElement[] {
  return [...(panel.value?.querySelectorAll<HTMLElement>(FOCUSABLE) ?? [])];
}

/** Everything else on the page cannot be reached while the drawer is open. */
function setBackgroundInert(inert: boolean): void {
  if (!inert) {
    madeInert.forEach((element) => element.removeAttribute(INERT));
    madeInert = [];
    return;
  }
  madeInert = [...document.body.children].filter((element) => element !== root.value
    && !element.hasAttribute(INERT));
  madeInert.forEach((element) => element.setAttribute(INERT, ''));
}

/** Back to the opener; if it is gone or hidden (the desktop layout hides the menu button), to the fallback. */
function returnFocus(): void {
  const target = opener;
  opener = null;
  if (target !== null && target.isConnected && target.checkVisibility?.() !== false) {
    target.focus();
  }
  if (target === null || document.activeElement !== target) {
    document.getElementById(props.fallbackFocusId)?.focus();
  }
}

watch(() => props.open, async (open) => {
  if (open) {
    opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    await nextTick();
    setBackgroundInert(true);
    (focusables()[0] ?? panel.value)?.focus();
    return;
  }
  setBackgroundInert(false);
  returnFocus();
});

let closeQuery: MediaQueryList | null = null;
function closeWhenMatching(event: MediaQueryListEvent): void {
  if (event.matches && props.open) {
    emit('close');
  }
}
onMounted(() => {
  closeQuery = window.matchMedia(props.closeWhen);
  closeQuery.addEventListener('change', closeWhenMatching);
});

onBeforeUnmount(() => {
  closeQuery?.removeEventListener('change', closeWhenMatching);
  setBackgroundInert(false);
});

/** Tab and Shift+Tab wrap around inside the drawer. */
function keepFocusInside(event: KeyboardEvent): void {
  const elements = focusables();
  const first = elements[0];
  const last = elements[elements.length - 1];
  if (first === undefined || last === undefined) {
    event.preventDefault();
    return;
  }
  if (event.shiftKey && document.activeElement === first) {
    event.preventDefault();
    last.focus();
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault();
    first.focus();
  }
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') {
    event.preventDefault();
    emit('close');
  } else if (event.key === 'Tab') {
    keepFocusInside(event);
  }
}
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <Teleport to="body">
    <div v-if="open" ref="root" class="ui-drawer">
      <div class="ui-drawer__mask" @click="emit('close')"></div>
      <div
        :id="id"
        ref="panel"
        v-bind="passed"
        class="ui-drawer__panel"
        role="dialog"
        aria-modal="true"
        :aria-label="label"
        tabindex="-1"
        @keydown="onKeydown"
      >
        <slot />
      </div>
    </div>
  </Teleport>
</template>

<style>
.ui-drawer {
  position: fixed;
  inset: 0;
  z-index: 1000;
}

.ui-drawer__mask {
  position: absolute;
  inset: 0;
  background: rgb(0 0 0 / 45%);
}

.ui-drawer__panel {
  position: absolute;
  inset: 0 auto 0 0;
  width: min(var(--app-nav-width), 85vw);
  overflow-y: auto;
  background: var(--app-nav-background);
  color: var(--app-nav-text);
  outline: none;
}
</style>
