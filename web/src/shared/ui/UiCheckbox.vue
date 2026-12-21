<script setup lang="ts">
import { computed } from 'vue';
import Checkbox from 'openvue/checkbox';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';

/**
 * A labelled check box (D10) with the messages of its field below it (W00.7: `aria-invalid`, `aria-describedby`);
 * `blur` lets a form check it when it is left. `hint`: a short text below it, read with it (why it cannot be changed).
 */
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  disabled?: boolean;
  errors?: readonly FieldMessage[];
  hint?: string;
}>(), { disabled: false, errors: () => [], hint: undefined });
const emit = defineEmits<{ blur: [] }>();
const checked = defineModel<boolean>({ required: true });
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
const errorsId = computed(() => `${props.id}-errors`);
const hintId = computed(() => `${props.id}-hint`);
const invalid = computed(() => props.errors.length > 0);
const inputAttributes = computed(() => ({ 'aria-describedby': [props.hint === undefined ? undefined : hintId.value,
  invalid.value ? errorsId.value : undefined].filter((id) => id !== undefined).join(' ') || undefined }));
</script>

<template>
  <div class="ui-checkbox-field" v-bind="passed">
    <span class="ui-checkbox">
      <Checkbox v-model="checked" :input-id="id" :disabled="disabled" :invalid="invalid" binary
        :pt="{ input: inputAttributes }" @blur="emit('blur')" />
      <label :for="id">{{ label }}</label>
    </span>
    <small v-if="props.hint !== undefined" :id="hintId" class="ui-field-hint">{{ props.hint }}</small>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style>
.ui-checkbox-field {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.ui-checkbox {
  display: inline-flex;
  align-items: center;
  gap: var(--app-space-2);
}
</style>
