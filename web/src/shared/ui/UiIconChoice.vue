<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import type { IconName } from './icons';
import { usePassedAttributes } from './passedAttributes';
import UiIcon from './UiIcon.vue';

/** One symbol to choose: its value, its accessible name and its icon. */
export interface IconOption {
  value: string;
  label: string;
  icon: IconName;
}

/**
 * W09.1: a choice among symbols, all of them in view: a radio group of the browser (one stop with Tab, the arrow keys
 * choose), so every symbol has its label as accessible name. The label of the chosen one stands next to the field's
 * label, that of the others in the browser's tooltip. `id` is on the radio button that Tab reaches, so a form can focus
 * it. `blur` comes when the focus leaves the group.
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  options: readonly IconOption[];
  errors?: readonly FieldMessage[];
}>(), { errors: () => [] });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<string>({ required: true });
const passed = usePassedAttributes();
const group = useTemplateRef<HTMLElement>('group');
const labelId = computed(() => `${props.id}-label`);
const errorsId = computed(() => `${props.id}-errors`);
const invalid = computed(() => props.errors.length > 0);
const chosen = computed(() => props.options.find((option) => option.value === value.value));
/** The radio button Tab reaches: the chosen one, else the first. */
const reached = computed(() => (chosen.value ?? props.options[0])?.value);

function focusLeft(event: FocusEvent): void {
  if (!(event.relatedTarget instanceof Node && group.value?.contains(event.relatedTarget) === true)) {
    emit('blur');
  }
}
</script>

<template>
  <div v-bind="passed" class="ui-icon-choice">
    <span class="ui-icon-choice__head">
      <span :id="labelId" class="ui-icon-choice__label">{{ props.label }}</span>
      <span v-if="chosen !== undefined" class="ui-icon-choice__chosen" aria-hidden="true">{{ chosen.label }}</span>
    </span>
    <div ref="group" class="ui-icon-choice__options" role="radiogroup" :aria-labelledby="labelId"
      :aria-invalid="invalid ? 'true' : undefined" :aria-describedby="invalid ? errorsId : undefined"
      @focusout="focusLeft">
      <label v-for="option in props.options" :key="option.value" class="ui-icon-choice__option" :title="option.label">
        <input :id="option.value === reached ? props.id : undefined" v-model="value" class="ui-icon-choice__input"
          type="radio" :name="props.id" :value="option.value" :aria-label="option.label" />
        <span class="ui-icon-choice__tile"><UiIcon :name="option.icon" /></span>
      </label>
    </div>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style>
.ui-icon-choice {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.ui-icon-choice__head {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
  align-items: baseline;
}

.ui-icon-choice__label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.ui-icon-choice__chosen {
  font-weight: 600;
}

/* Q-UX-1 (tablets): every symbol is large enough for a finger; as many beside each other as fit. */
.ui-icon-choice__options {
  display: grid;
  grid-template-columns: repeat(auto-fill, 2.75rem);
  gap: var(--app-space-1);
}

.ui-icon-choice__option {
  position: relative;
  display: block;
  height: 2.75rem;
  cursor: pointer; /* on the whole option: the icon lies above the radio button */
}

.ui-icon-choice__input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  margin: 0;
  cursor: inherit;
  opacity: 0;
}

.ui-icon-choice__tile {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  color: var(--app-text);
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: 6px;
}

.ui-icon-choice__tile .ui-icon {
  width: 1.5rem;
  height: 1.5rem;
}

.ui-icon-choice__input:hover + .ui-icon-choice__tile {
  border-color: var(--app-selected);
}

.ui-icon-choice__input:checked + .ui-icon-choice__tile {
  color: var(--app-selected-text);
  background: var(--app-selected);
  border-color: var(--app-selected);
}

.ui-icon-choice__input:focus-visible + .ui-icon-choice__tile {
  outline: 2px solid var(--app-focus);
  outline-offset: 2px;
}

/* N4: in forced colours the filled background is gone; the system's highlight marks the chosen symbol. */
@media (forced-colors: active) {
  .ui-icon-choice__input:focus-visible + .ui-icon-choice__tile {
    outline-color: CanvasText; /* the chosen one keeps its own colours, so the ring needs a system colour, too */
  }

  .ui-icon-choice__input:checked + .ui-icon-choice__tile {
    forced-color-adjust: none;
    background: Highlight;
  }

  .ui-icon-choice__input:checked + .ui-icon-choice__tile .ui-icon {
    background-color: HighlightText;
  }
}
</style>
