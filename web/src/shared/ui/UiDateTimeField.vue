<script setup lang="ts">
import { computed } from 'vue';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';
import './nativeInput.css';

/**
 * A point in time as date and time of day (FM-BK-5), the browser's own input, shown in the browser's format. The value is
 * `YYYY-MM-DDTHH:MM` without a zone (`instantOf` of `@/shared/format` reads it in the installation's), `''` when empty and
 * `INCOMPLETE` while only a part is typed, which the browser itself reports as empty: the form's `localDateTime()` rule
 * refuses it, or "yesterday" without a time would silently mean nothing.
 */
const INCOMPLETE = 'INCOMPLETE';
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  errors?: readonly FieldMessage[];
  hint?: string;
  required?: boolean;
  disabled?: boolean;
}>(), { errors: () => [], hint: undefined, required: false, disabled: false });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<string>({ required: true });
const passed = usePassedAttributes();
const errorsId = computed(() => `${props.id}-errors`);
const hintId = computed(() => `${props.id}-hint`);
const invalid = computed(() => props.errors.length > 0);
const describedBy = computed(() => [props.hint === undefined ? undefined : hintId.value,
  invalid.value ? errorsId.value : undefined].filter((id) => id !== undefined).join(' ') || undefined);

function read(event: Event): void {
  const input = event.target as HTMLInputElement;
  value.value = input.validity.badInput ? INCOMPLETE : input.value;
}

/** A part that was typed fires no `input`: it is noticed when the field is left. */
function left(event: Event): void {
  read(event);
  emit('blur');
}
</script>

<template>
  <div class="ui-text-field">
    <label :for="props.id">{{ props.label }}</label>
    <input
      v-bind="passed"
      :id="props.id"
      :value="value === INCOMPLETE ? undefined : value"
      class="ui-native-input ui-date-time-input"
      :class="{ 'ui-native-input--invalid': invalid }"
      type="datetime-local"
      :required="props.required"
      :disabled="props.disabled"
      :aria-invalid="invalid ? 'true' : undefined"
      :aria-describedby="describedBy"
      @input="read"
      @blur="left"
    >
    <small v-if="props.hint !== undefined" :id="hintId" class="ui-field-hint">{{ props.hint }}</small>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style scoped>
.ui-date-time-input {
  max-width: 16rem;
}
</style>
