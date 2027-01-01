<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { computed } from 'vue';
import InputText from 'openvue/inputtext';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';

/**
 * A labelled single-line input with the messages of its field below it (W00.7: errors at the field, `aria-invalid`,
 * `aria-describedby`). `type="date"` is the browser's date input (value `YYYY-MM-DD`, keyboard and calendar);
 * numbers are typed as text with `inputmode="decimal"` and read in the user's language (`parseDecimalInput`).
 * `blur` lets a form check the field when it is left. `class`, `aria-*` and `data-*` go to the input element (N9).
 */
defineOptions({ inheritAttrs: false });
/** `hint`: the hint with marks of its own (a part in another language); the property still says that there is one. */
defineSlots<{ hint?: () => unknown }>();
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  /** Language of the label (`lang`) where it is not that of the page: a text the server sent earlier. */
  labelLang?: string | undefined;
  type?: 'text' | 'password' | 'email' | 'date' | 'search';
  errors?: readonly FieldMessage[];
  /** A hint below the field (format, limits), read with the field. */
  hint?: string;
  autocomplete?: string;
  autocapitalize?: 'off' | 'none' | 'on' | 'sentences' | 'words' | 'characters';
  spellcheck?: boolean;
  inputmode?: 'text' | 'decimal' | 'numeric' | 'email' | 'search';
  maxlength?: number;
  required?: boolean;
  disabled?: boolean;
  readonly?: boolean;
  /** What the field is when it unfolds choices (`aria-expanded`, `aria-controls`). */
  role?: 'combobox';
  /** `date`: the earliest and latest date (`YYYY-MM-DD`). */
  min?: string;
  max?: string;
}>(), {
  labelLang: undefined, type: 'text', errors: () => [], hint: undefined, autocomplete: undefined, autocapitalize: undefined,
  spellcheck: undefined, inputmode: undefined, maxlength: undefined, required: false, disabled: false, readonly: false,
  role: undefined, min: undefined, max: undefined,
});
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
    <InputText
      v-bind="passed"
      :id="props.id"
      v-model="value"
      :type="props.type"
      :role="props.role"
      :autocomplete="props.autocomplete"
      :autocapitalize="props.autocapitalize"
      :spellcheck="props.spellcheck"
      :inputmode="props.inputmode"
      :maxlength="props.maxlength"
      :min="props.min"
      :max="props.max"
      :required="props.required"
      :disabled="props.disabled"
      :readonly="props.readonly"
      fluid
      :invalid="invalid"
      :aria-invalid="invalid ? 'true' : undefined"
      :aria-describedby="describedBy"
      @blur="emit('blur')"
    />
    <small v-if="props.hint !== undefined" :id="hintId" class="ui-field-hint"><slot name="hint">{{ props.hint }}</slot></small>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style>
.ui-text-field {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.ui-text-field > label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

/* PREFILLED_FIELD_CLASS: what is in the field was filled in for the user (W05.1); the hint says from where. */
.ui-text-field .ui-field-prefilled {
  background: var(--app-prefilled-background);
  border-color: var(--app-prefilled);
}

.ui-text-field:has(.ui-field-prefilled) .ui-field-hint,
.ui-checkbox-field.ui-field-prefilled .ui-field-hint {
  color: var(--app-prefilled);
}

.ui-field-hint {
  color: var(--app-text-muted);
  font-size: 0.8125rem;
}
</style>
