<script setup lang="ts">
import { computed, ref, useId } from 'vue';
import { useModal } from './modal';
import { usePassedAttributes } from './passedAttributes';
import { LAYER } from './layers';
import UiButton from './UiButton.vue';

/**
 * A modal dialog (D10, W00.7) with a title: focus moves into it and stays there, the page behind is inert, Escape and
 * the close button emit `close` (the parent decides: a form asks about unsaved changes first), and the focus returns
 * to the opener. Content in the default slot, buttons in `footer`. `size`: `small` for questions, `medium` for forms.
 * Clicking beside the dialog does nothing: a form must not vanish by a stray click, and the focus stays where it is, or
 * Escape would no longer reach the dialog (Q-UX-1).
 */
const props = withDefaults(defineProps<{
  open: boolean;
  title: string;
  /** Accessible name of the close button. */
  closeLabel: string;
  size?: 'small' | 'medium' | 'large';
  /** `alertdialog` for a question that needs an answer (confirmation). */
  role?: 'dialog' | 'alertdialog';
}>(), { size: 'medium', role: 'dialog' });
const emit = defineEmits<{
  close: [];
  /** A key pressed anywhere in the dialog, before its target gets it. */
  key: [event: KeyboardEvent];
}>();
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
const titleId = useId();
const bodyId = useId();
const root = ref<HTMLElement | null>(null);
const panel = ref<HTMLElement | null>(null);
const sizeClass = computed(() => `ui-dialog__panel--${props.size}`);

/** The first field of the content, else the first button of the footer, never the close button in the corner. */
function initialFocus(): HTMLElement | null | undefined {
  return panel.value?.querySelector<HTMLElement>('.ui-dialog__body :is(input, select, textarea, button):not([disabled])')
    ?? panel.value?.querySelector<HTMLElement>('.ui-dialog__footer button:not([disabled])');
}

const onKeydown = useModal({ open: () => props.open, root, panel, initialFocus, close: () => emit('close') });
</script>

<template>
  <Teleport to="body">
    <div v-if="open" ref="root" class="ui-dialog" :style="{ zIndex: LAYER.dialog }">
      <div class="ui-dialog__mask" @mousedown.prevent></div>
      <div
        ref="panel"
        v-bind="passed"
        class="ui-dialog__panel"
        :class="sizeClass"
        :role="props.role"
        aria-modal="true"
        :aria-labelledby="titleId"
        :aria-describedby="props.role === 'alertdialog' ? bodyId : undefined"
        tabindex="-1"
        @keydown.capture="emit('key', $event)"
        @keydown="onKeydown"
      >
        <header class="ui-dialog__header">
          <h2 :id="titleId" class="ui-dialog__title">{{ title }}</h2>
          <UiButton icon="close" variant="quiet" :aria-label="closeLabel" @click="emit('close')" />
        </header>
        <div :id="bodyId" class="ui-dialog__body"><slot /></div>
        <footer v-if="$slots.footer" class="ui-dialog__footer"><slot name="footer" /></footer>
      </div>
    </div>
  </Teleport>
</template>

<style>
.ui-dialog {
  position: fixed;
  inset: 0;
  display: grid;
  place-items: center;
  padding: var(--app-space-4);
  /* the panel keeps clear of the notices, which lie above the mask */
  padding-bottom: calc(var(--app-space-4) + var(--app-notice-area-height, 0px));
}

.ui-dialog__mask {
  position: absolute;
  inset: 0;
  background: rgb(0 0 0 / 45%);
}

.ui-dialog__panel {
  position: relative;
  display: flex;
  flex-direction: column;
  max-height: calc(100vh - 2 * var(--app-space-4) - var(--app-notice-area-height, 0px));
  width: 100%;
  background: var(--app-surface);
  color: var(--app-text);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
  box-shadow: 0 12px 32px rgb(0 0 0 / 25%);
  outline: none;
}

.ui-dialog__panel--small {
  max-width: 28rem;
}

.ui-dialog__panel--medium {
  max-width: 40rem;
}

.ui-dialog__panel--large {
  max-width: 64rem;
}

.ui-dialog__header {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
  padding: var(--app-space-3) var(--app-space-3) var(--app-space-2) var(--app-space-5);
}

.ui-dialog__title {
  flex: 1 1 auto;
  margin: 0;
  font-size: 1.125rem;
  font-weight: 650;
}

.ui-dialog__body {
  overflow-y: auto;
  padding: var(--app-space-2) var(--app-space-5) var(--app-space-4);
}

/* DIALOG_ACTIONS_CLASS: the actions of a form in the content stay visible at the bottom while the content scrolls. */
.ui-dialog__body .ui-dialog-actions {
  position: sticky;
  bottom: calc(-1 * var(--app-space-4));
  margin-bottom: calc(-1 * var(--app-space-4));
  padding: var(--app-space-3) 0 var(--app-space-4);
  background: var(--app-surface);
}

.ui-dialog__footer {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: var(--app-space-2);
  padding: var(--app-space-3) var(--app-space-5) var(--app-space-4);
  border-top: 1px solid var(--app-border);
}
</style>
