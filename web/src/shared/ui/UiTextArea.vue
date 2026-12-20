<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { computed } from 'vue';
import Textarea from 'openvue/textarea';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';

/** A labelled multi-line input (D10, W00.7) with the messages of its field below it; it grows with its text. */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  errors?: readonly FieldMessage[];
  rows?: number;
  maxlength?: number;
  required?: boolean;
  disabled?: boolean;
  /** Shown and selectable, not editable (a text to copy by hand). */
  readonly?: boolean;
}>(), { errors: () => [], rows: 3, maxlength: undefined, required: false, disabled: false, readonly: false });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<string>({ required: true });
const errorsId = computed(() => `${props.id}-errors`);
const invalid = computed(() => props.errors.length > 0);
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
      :aria-describedby="invalid ? errorsId : undefined"
      @blur="emit('blur')"
    />
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>
