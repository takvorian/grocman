<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { nextTick, ref, useId } from 'vue';
import type { ChoiceOption } from './choice';

/**
 * A choice among a few options side by side (D10), a radio group: arrow keys move, the selected option is filled.
 * The selection follows `modelValue` only: a change is emitted, and the parent decides (it may refuse or be slow).
 */
const props = defineProps<{ modelValue: string; options: readonly ChoiceOption[]; label: string }>();
const emit = defineEmits<{ 'update:modelValue': [value: string] }>();
const name = useId();
const group = ref<HTMLElement | null>(null);

async function choose(value: string): Promise<void> {
  emit('update:modelValue', value);
  await nextTick();
  for (const input of group.value?.querySelectorAll('input') ?? []) {
    input.checked = input.value === props.modelValue;
  }
}
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <div ref="group" v-bind="passed" class="ui-segmented" role="radiogroup" :aria-label="label">
    <label v-for="option in options" :key="option.value" class="ui-segmented__option">
      <input
        class="ui-segmented__input"
        type="radio"
        :name="name"
        :value="option.value"
        :checked="option.value === modelValue"
        :aria-label="option.label"
        @change="choose(option.value)"
      />
      <span class="ui-segmented__label" :lang="option.lang" aria-hidden="true">{{ option.short ?? option.label }}</span>
    </label>
  </div>
</template>

<style>
.ui-segmented {
  display: inline-flex;
  border: 1px solid var(--app-border-strong);
  border-radius: var(--app-radius);
  overflow: hidden;
}

.ui-segmented__option {
  position: relative;
  display: inline-flex;
}

.ui-segmented__option + .ui-segmented__option {
  border-left: 1px solid var(--app-border-strong);
}

.ui-segmented__input {
  position: absolute;
  opacity: 0;
  inset: 0;
  margin: 0;
  cursor: pointer;
}

.ui-segmented__label {
  padding: var(--app-space-1) var(--app-space-3);
  font-size: 0.8125rem;
  font-weight: 600;
  color: var(--app-text-muted);
  background: var(--app-surface);
}

.ui-segmented__input:checked + .ui-segmented__label {
  background: var(--app-selected);
  color: var(--app-selected-text);
}

.ui-segmented__input:focus-visible + .ui-segmented__label {
  outline: 2px solid var(--app-focus);
  outline-offset: -4px;
}

/* N4: in forced colours the filled background is gone; the system's highlight marks the selected language. */
@media (forced-colors: active) {
  .ui-segmented__input:checked + .ui-segmented__label {
    forced-color-adjust: none;
    background: Highlight;
    color: HighlightText;
  }
}
</style>
