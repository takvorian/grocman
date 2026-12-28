<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import type { ChoiceOption } from './choice';
import { LAYER } from './layers';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';
import { usePopupClosing } from './popup';
import UiColorMarker from './UiColorMarker.vue';

/**
 * Several values of a few options (W00.7 roles of a user, W00.6 a multi-choice filter): a group of the browser's own
 * check boxes under a legend, which every screen reader and keyboard handles. The value is the chosen values in the
 * order of the options. `id` is the first check box's (the form focuses it); `blur` comes when the focus leaves the
 * group. `summary` folds the group into a disclosure that shows it (for list toolbars: "Category: 2 chosen"); the
 * unfolded group is then a popup (`LAYER.popups`), placed by its user, and closes like one (`usePopupClosing`).
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  options: readonly ChoiceOption[];
  errors?: readonly FieldMessage[];
  summary?: string;
  disabled?: boolean;
  /** Not all options are there (yet): chosen values that are not among them stay chosen. */
  incomplete?: boolean;
}>(), { errors: () => [], summary: undefined, disabled: false, incomplete: false });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<readonly string[]>({ required: true });
const passed = usePassedAttributes();
const group = useTemplateRef<HTMLElement>('group');
const frame = useTemplateRef<HTMLElement>('frame');
const errorsId = computed(() => `${props.id}-errors`);
const invalid = computed(() => props.errors.length > 0);

function optionId(index: number): string {
  return index === 0 ? props.id : `${props.id}-${index}`;
}

function toggle(option: string, checked: boolean): void {
  const chosen = new Set(value.value);
  if (checked) {
    chosen.add(option);
  } else {
    chosen.delete(option);
  }
  const offered = props.options.map((entry) => entry.value);
  const unknown = props.incomplete ? value.value.filter((entry) => !offered.includes(entry)) : [];
  value.value = [...offered.filter((entry) => chosen.has(entry)), ...unknown];
}

const closing = usePopupClosing({
  root: group,
  isOpen: () => frame.value instanceof HTMLDetailsElement && frame.value.open,
  close: () => frame.value?.removeAttribute('open'),
  opener: () => frame.value?.querySelector('summary'),
});

function focusLeft(event: FocusEvent): void {
  closing.onFocusout(event);
  if (!(event.relatedTarget instanceof Node && group.value?.contains(event.relatedTarget) === true)) {
    emit('blur');
  }
}
</script>

<template>
  <div ref="group" class="ui-multi-select" v-bind="passed" @focusout="focusLeft"
    @keydown="closing.onKeydown">
    <component :is="props.summary === undefined ? 'div' : 'details'" ref="frame" class="ui-multi-select__frame">
      <summary v-if="props.summary !== undefined" class="ui-multi-select__summary">{{ props.summary }}</summary>
      <fieldset class="ui-multi-select__group" :disabled="props.disabled"
        :style="props.summary === undefined ? undefined : { zIndex: LAYER.popups }">
        <legend>{{ props.label }}</legend>
        <label v-for="(option, index) in props.options" :key="option.value" class="ui-multi-select__option">
          <input :id="optionId(index)" type="checkbox" :checked="value.includes(option.value)"
            :aria-invalid="invalid ? 'true' : undefined" :aria-describedby="invalid ? errorsId : undefined"
            @change="toggle(option.value, ($event.target as HTMLInputElement).checked)">
          <UiColorMarker v-if="option.color !== undefined" :color="option.color" :label="option.label" />
          <span v-else :lang="option.lang">{{ option.label }}</span>
        </label>
      </fieldset>
    </component>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style>
.ui-multi-select__group {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
  margin: 0;
  padding: 0;
  border: 0;
}

.ui-multi-select__group legend {
  padding: 0;
  margin-bottom: var(--app-space-1);
}

.ui-multi-select__option {
  display: inline-flex;
  align-items: center;
  gap: var(--app-space-2);
}

.ui-multi-select__option input {
  width: 1.125rem;
  height: 1.125rem;
  accent-color: var(--app-selected);
}

.ui-multi-select__option input:focus-visible {
  outline: 2px solid var(--app-focus);
  outline-offset: 2px;
}

.ui-multi-select__summary {
  min-height: 2.5rem;
  padding: 0.5rem 0.75rem;
  cursor: pointer;
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: 6px;
}

details.ui-multi-select__frame[open] .ui-multi-select__group {
  padding: var(--app-space-2) var(--app-space-3);
}
</style>
