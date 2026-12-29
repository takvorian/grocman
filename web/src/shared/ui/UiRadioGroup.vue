<script setup lang="ts" generic="Option extends { readonly value: string; readonly disabled?: boolean }">
import { computed, useId } from 'vue';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';

/**
 * A choice of one among a few records, one below the other, each with more to say than a name (W19: a stock entry with its
 * place, amount and date): a radio group, arrow keys move. The slot `option` draws an option and is its accessible name,
 * so why one is `disabled` is said there, too.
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
/** The option Tab leads to: the chosen one, else the first that can be chosen. */
const entrance = computed(() => (props.options.some(({ value }) => value === chosen.value) ? chosen.value
  : props.options.find((option) => option.disabled !== true)?.value));

function left(event: FocusEvent): void {
  const group = event.currentTarget as HTMLElement;
  if (!(event.relatedTarget instanceof Node && group.contains(event.relatedTarget))) {
    emit('blur');
  }
}
</script>

<template>
  <fieldset v-bind="passed" class="ui-radio-group" role="radiogroup" :aria-required="required || undefined"
    :aria-invalid="invalid || undefined" :aria-describedby="invalid ? errorsId : undefined" @focusout="left">
    <legend class="ui-radio-group__legend">{{ label }}</legend>
    <label v-for="option in options" :key="option.value" class="ui-radio-group__option"
      :class="{ 'ui-radio-group__option--chosen': option.value === chosen, 'ui-radio-group__option--disabled': option.disabled }">
      <input :id="option.value === entrance ? id : undefined" v-model="chosen" type="radio" :name="name"
        :value="option.value" :disabled="disabled || option.disabled">
      <span class="ui-radio-group__content"><slot name="option" :option="option" /></span>
    </label>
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
  display: flex;
  gap: var(--app-space-2);
  align-items: baseline;
  padding: var(--app-space-2) var(--app-space-3);
  border: 1px solid var(--app-border);
  cursor: pointer;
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
