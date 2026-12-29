<script setup lang="ts" generic="Option extends { readonly value: string; readonly disabled?: boolean; readonly note?: string | undefined }">
import { computed, useId, useTemplateRef } from 'vue';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { useFocusHandOver } from './focusHandOver';
import { usePassedAttributes } from './passedAttributes';

/**
 * A choice of one among a few records, one below the other, each with more to say than a name (W19: a stock entry with its
 * place, amount and date): a radio group, arrow keys move. The slot `option` draws an option and is its accessible name; its
 * `note` stands below and is its description: why it is `disabled`, or what must be known about it. An option that is chosen when it
 * becomes disabled stays chosen, for the group never changes a choice by itself; only the focus goes to the next one that can be used.
 * `id` belongs to the radio button that has the focus of the group, so a form can lead to it. For a few words side by side
 * use `UiSegmented`, for a long list of names `UiSelectField`.
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  options: readonly Option[];
  errors?: readonly FieldMessage[];
  required?: boolean;
  disabled?: boolean;
}>(), { errors: () => [], required: false, disabled: false });
const emit = defineEmits<{ blur: [] }>();
defineSlots<{ option: (scope: { option: Option }) => unknown }>();
const chosen = defineModel<string>({ required: true });
const passed = usePassedAttributes();
const name = useId();
const errorsId = computed(() => `${props.id}-errors`);
const invalid = computed(() => props.errors.length > 0);
const usable = computed(() => props.options.filter(({ disabled }) => disabled !== true));
/** The option Tab leads to: the chosen one, else the first; one that is disabled cannot have the focus. */
const entrance = computed(() => (usable.value.find(({ value }) => value === chosen.value) ?? usable.value[0])?.value);
const noteId = ({ value }: Option): string => `${props.id}-note-${value}`;
const root = useTemplateRef<HTMLElement>('root');
useFocusHandOver(() => root.value, 'input[type="radio"]');

function left(event: FocusEvent): void {
  const group = event.currentTarget as HTMLElement;
  if (!(event.relatedTarget instanceof Node && group.contains(event.relatedTarget))) {
    emit('blur');
  }
}
</script>

<template>
  <fieldset v-bind="passed" ref="root" class="ui-radio-group" role="radiogroup" :aria-required="required || undefined"
    :aria-invalid="invalid || undefined" :aria-describedby="invalid ? errorsId : undefined" @focusout="left">
    <legend class="ui-radio-group__legend">{{ label }}</legend>
    <div v-for="option in options" :key="option.value" class="ui-radio-group__option"
      :class="{ 'ui-radio-group__option--chosen': option.value === chosen, 'ui-radio-group__option--disabled': option.disabled }">
      <label class="ui-radio-group__label">
        <input :id="option.value === entrance ? id : undefined" v-model="chosen" type="radio" :name="name"
          :value="option.value" :disabled="disabled || option.disabled" :aria-describedby="option.note === undefined ? undefined : noteId(option)">
        <span class="ui-radio-group__content"><slot name="option" :option="option" /></span>
      </label>
      <span v-if="option.note !== undefined" :id="noteId(option)" class="ui-radio-group__note">{{ option.note }}</span>
    </div>
    <FieldErrors :id="errorsId" :errors="errors" />
  </fieldset>
</template>

<style scoped>
.ui-radio-group {
  min-width: 0;
  margin: 0;
  padding: 0;
  border: 0;
}

.ui-radio-group__legend {
  padding: 0;
  margin-bottom: var(--app-space-1);
  font-weight: 600;
}

.ui-radio-group__option {
  border: 1px solid var(--app-border);
}

/* the whole row can be pressed, as far as it is not a note */
.ui-radio-group__label {
  display: flex;
  gap: var(--app-space-2);
  align-items: baseline;
  padding: var(--app-space-2) var(--app-space-3);
  cursor: pointer;
}

.ui-radio-group__note {
  display: block;
  padding: 0 var(--app-space-3) var(--app-space-2);
  font-size: 0.875rem;
}

.ui-radio-group__option + .ui-radio-group__option {
  border-top: 0;
}

.ui-radio-group__option--chosen {
  background: var(--app-selected);
  color: var(--app-selected-text);
}

.ui-radio-group__option--disabled {
  color: var(--app-text-muted);
}

.ui-radio-group__option--disabled .ui-radio-group__label {
  cursor: default;
}

.ui-radio-group__option:focus-within {
  outline: 2px solid var(--app-focus);
  outline-offset: -2px;
}

.ui-radio-group__content {
  flex: 1 1 auto;
  min-width: 0;
}
</style>
