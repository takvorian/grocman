<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { computed } from 'vue';
import Textarea from 'openvue/textarea';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';

/**
 * A labelled multi-line input (D10, W00.7) with the messages of its field below it; it grows with its text. `hint`
 * is shown below the field and read with it (like UiTextField). `readonly` keeps the field focusable and readable
 * while its value must not change (a save in progress); `disabled` takes it out of the tab order.
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  errors?: readonly FieldMessage[];
  /** A hint below the field (format, placeholders), read with the field. */
  hint?: string;
  rows?: number;
  maxlength?: number;
  required?: boolean;
  disabled?: boolean;
  /** Shown and selectable, not editable (a text to copy by hand). */
  readonly?: boolean;
}>(), { errors: () => [], hint: undefined, rows: 3, maxlength: undefined, required: false, disabled: false,
  readonly: false });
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
    <label :for="props.id">{{ props.label }}</label>
    <Textarea
      v-bind="passed"
      :id="props.id"
      v-model="value"
      :rows="props.rows"
      :maxlength="props.maxlength"
      :required="props.required"
      :disabled="props.disabled"
      :readonly="props.readonly"
      auto-resize
      fluid
      :invalid="invalid"
      :aria-invalid="invalid ? 'true' : undefined"
      :aria-describedby="describedBy"
      @blur="emit('blur')"
    />
    <small v-if="props.hint !== undefined" :id="hintId" class="ui-field-hint">{{ props.hint }}</small>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>
