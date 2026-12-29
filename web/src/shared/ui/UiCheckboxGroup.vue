<script setup lang="ts" generic="Option extends { readonly value: string; readonly disabled?: boolean }">
import { computed, onBeforeUpdate, onUpdated, useTemplateRef } from 'vue';
import { isFocusLost, rememberFocus } from '@/shared/composables/focusReturn';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';

/**
 * A choice of several among a few records, one below the other, each with more to say than a name (W20.3: stock entries with place,
 * amount and date). The slot `option` draws an option and is its accessible name, so why one is `disabled` is said there, too. The value is
 * the chosen values in the order of the options. `id` belongs to the first box that can be used, so a form can lead to it. For a choice of one use
 * `UiRadioGroup`, for a long list of names `UiMultiSelect`. A box that goes, or can no longer be used, hands the focus to the next one (Q-UX-1).
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  options: readonly Option[];
  errors?: readonly FieldMessage[];
}>(), { errors: () => [] });
const emit = defineEmits<{ blur: [] }>();
defineSlots<{ option: (scope: { option: Option }) => unknown }>();
const chosen = defineModel<string[]>({ required: true });
const passed = usePassedAttributes();
const errorsId = computed(() => `${props.id}-errors`);
const invalid = computed(() => props.errors.length > 0);
const entrance = computed(() => props.options.find(({ disabled }) => disabled !== true)?.value);

const root = useTemplateRef<HTMLElement>('root');
const boxes = (): HTMLInputElement[] => [...root.value?.querySelectorAll<HTMLInputElement>('input[type="checkbox"]') ?? []];
/** The place of the box with the focus before the options change; -1: it is elsewhere. */
let place = -1;
onBeforeUpdate(() => {
  place = boxes().findIndex((box) => box === document.activeElement);
});
onUpdated(() => {
  if (place >= 0 && isFocusLost()) {
    const usable = (box: HTMLInputElement): boolean => !box.disabled;
    const [before, after] = [boxes().slice(0, place), boxes().slice(place)];
    (after.find(usable) ?? before.reverse().find(usable))?.focus();
  }
});

function choose(value: string, isChosen: boolean): void {
  const returnFocus = rememberFocus(); // the whole group may go with its last box
  chosen.value = props.options.map((option) => option.value)
    .filter((one) => (one === value ? isChosen : chosen.value.includes(one)));
  void returnFocus();
}

function left(event: FocusEvent): void {
  const group = event.currentTarget as HTMLElement;
  if (!(event.relatedTarget instanceof Node && group.contains(event.relatedTarget))) {
    emit('blur');
  }
}
</script>

<template>
  <fieldset v-bind="passed" ref="root" class="ui-checkbox-group" @focusout="left">
    <legend class="ui-checkbox-group__legend">{{ label }}</legend>
    <label v-for="option in options" :key="option.value" class="ui-checkbox-group__option"
      :class="{ 'ui-checkbox-group__option--chosen': chosen.includes(option.value), 'ui-checkbox-group__option--disabled': option.disabled }">
      <input :id="option.value === entrance ? id : undefined" type="checkbox" :checked="chosen.includes(option.value)"
        :disabled="option.disabled" :aria-invalid="invalid || undefined" :aria-describedby="invalid ? errorsId : undefined"
        @change="choose(option.value, ($event.target as HTMLInputElement).checked)">
      <span class="ui-checkbox-group__content"><slot name="option" :option="option" /></span>
    </label>
    <FieldErrors :id="errorsId" :errors="errors" />
  </fieldset>
</template>

<style scoped>
.ui-checkbox-group {
  min-width: 0;
  margin: 0;
  padding: 0;
  border: 0;
}

.ui-checkbox-group__legend {
  padding: 0;
  margin-bottom: var(--app-space-1);
  font-weight: 600;
}

.ui-checkbox-group__option {
  display: flex;
  gap: var(--app-space-2);
  align-items: baseline;
  padding: var(--app-space-2) var(--app-space-3);
  border: 1px solid var(--app-border);
  cursor: pointer;
}

.ui-checkbox-group__option + .ui-checkbox-group__option {
  border-top: 0;
}

.ui-checkbox-group__option--chosen {
  background: var(--app-selected);
  color: var(--app-selected-text);
}

.ui-checkbox-group__option--disabled {
  cursor: default;
}

.ui-checkbox-group__option:focus-within {
  outline: 2px solid var(--app-focus);
  outline-offset: -2px;
}

.ui-checkbox-group__content {
  flex: 1 1 auto;
  min-width: 0;
}
</style>
