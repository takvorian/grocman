<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { computed } from 'vue';
import type { ChoiceOption } from './choice';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';

/**
 * A labelled choice for forms and list filters (W00.7, W00.6): the browser's own select, which every screen reader,
 * keyboard and phone handles and which costs no bundle size. `placeholder` adds a first option with the value `''`
 * ("all", "please choose"). For a compact styled drop-down in the shell use UiSelect.
 */
defineOptions({ inheritAttrs: false });
/** `hint`: like UiTextField. */
defineSlots<{ hint?: () => unknown }>();
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  /** Language of the label (like UiTextField). */
  labelLang?: string | undefined;
  options: readonly ChoiceOption[];
  placeholder?: string;
  errors?: readonly FieldMessage[];
  /** A hint below the field, read with it (like UiTextField). */
  hint?: string;
  required?: boolean;
  disabled?: boolean;
}>(), { labelLang: undefined, placeholder: undefined, errors: () => [], hint: undefined, required: false, disabled: false });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<string>({ required: true });
const errorsId = computed(() => `${props.id}-errors`);
const hintId = computed(() => `${props.id}-hint`);
const invalid = computed(() => props.errors.length > 0);
const describedBy = computed(() => [props.hint === undefined ? undefined : hintId.value,
  invalid.value ? errorsId.value : undefined].filter((id) => id !== undefined).join(' ') || undefined);
const passed = usePassedAttributes();
</script>

<template>
  <div class="ui-text-field">
    <label :for="props.id" :lang="props.labelLang">{{ props.label }}</label>
    <select
      v-bind="passed"
      :id="props.id"
      v-model="value"
      class="ui-select-field"
      :class="{ 'ui-select-field--invalid': invalid }"
      :required="props.required"
      :disabled="props.disabled"
      :aria-invalid="invalid ? 'true' : undefined"
      :aria-describedby="describedBy"
      @blur="emit('blur')"
    >
      <option v-if="props.placeholder !== undefined" value="">{{ props.placeholder }}</option>
      <option v-for="option in props.options" :key="option.value" :value="option.value" :lang="option.lang">
        {{ option.label }}
      </option>
    </select>
    <small v-if="props.hint !== undefined" :id="hintId" class="ui-field-hint"><slot name="hint">{{ props.hint }}</slot></small>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style>
.ui-select-field {
  width: 100%;
  min-height: 2.5rem;
  padding: 0.5rem 0.75rem;
  font: inherit;
  color: var(--app-text);
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: 6px;
}

.ui-select-field:focus-visible {
  outline: 2px solid var(--app-focus);
  outline-offset: 1px;
}

.ui-select-field--invalid {
  border-color: var(--app-error);
}
</style>
