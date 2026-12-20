<script setup lang="ts">
import { MAX_DATE, MIN_DATE } from '@/shared/format';
import type { FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';
import UiTextField from './UiTextField.vue';

/**
 * W00.7: a calendar date, the browser's date input (keyboard and calendar; it shows the date in the browser's format).
 * The value is `YYYY-MM-DD` or `''`; the form's `calendarDate()` rule checks it (1900-01-01 to 9999-12-31).
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  errors?: readonly FieldMessage[];
  hint?: string;
  /** The earliest and latest date the field offers; default the range every database stores. */
  min?: string;
  max?: string;
  required?: boolean;
  disabled?: boolean;
}>(), { errors: () => [], hint: undefined, min: MIN_DATE, max: MAX_DATE, required: false, disabled: false });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<string>({ required: true });
const passed = usePassedAttributes();
</script>

<template>
  <UiTextField
    v-bind="passed"
    :id="props.id"
    v-model="value"
    type="date"
    :label="props.label"
    :errors="props.errors"
    :hint="props.hint"
    :min="props.min"
    :max="props.max"
    :required="props.required"
    :disabled="props.disabled"
    @blur="emit('blur')"
  />
</template>
