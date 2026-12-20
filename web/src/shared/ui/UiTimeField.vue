<script setup lang="ts">
import { computed } from 'vue';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';
import './nativeInput.css';

/**
 * A time of day (FM-SET, e.g. the time of the daily digest mail): the browser's time input, shown in the browser's
 * format, keyboard operable. The value is `HH:MM` (24 hours) or `''`.
 */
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
</script>

<template>
  <div class="ui-text-field">
    <label :for="props.id">{{ props.label }}</label>
    <input
      v-bind="passed"
      :id="props.id"
      v-model="value"
      class="ui-native-input ui-time-input"
      :class="{ 'ui-native-input--invalid': invalid }"
      type="time"
      step="60"
      :required="props.required"
      :disabled="props.disabled"
      :aria-invalid="invalid ? 'true' : undefined"
      :aria-describedby="describedBy"
      @blur="emit('blur')"
    >
    <small v-if="props.hint !== undefined" :id="hintId" class="ui-field-hint">{{ props.hint }}</small>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style scoped>
/* A time of day needs no full width. */
.ui-time-input {
  max-width: 10rem;
}
</style>
