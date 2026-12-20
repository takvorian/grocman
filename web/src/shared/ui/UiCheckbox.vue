<script setup lang="ts">
import { computed } from 'vue';
import Checkbox from 'openvue/checkbox';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';

/**
 * A labelled check box (D10) with the messages of its field below it (W00.7: `aria-invalid`, `aria-describedby`);
 * `blur` lets a form check it when it is left.
 */
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  disabled?: boolean;
  errors?: readonly FieldMessage[];
}>(), { disabled: false, errors: () => [] });
const emit = defineEmits<{ blur: [] }>();
const checked = defineModel<boolean>({ required: true });
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
const errorsId = computed(() => `${props.id}-errors`);
const invalid = computed(() => props.errors.length > 0);
const inputAttributes = computed(() => ({ 'aria-describedby': invalid.value ? errorsId.value : undefined }));
</script>

<template>
  <div class="ui-checkbox-field" v-bind="passed">
    <span class="ui-checkbox">
      <Checkbox v-model="checked" :input-id="id" :disabled="disabled" :invalid="invalid" binary
        :pt="{ input: inputAttributes }" @blur="emit('blur')" />
      <label :for="id">{{ label }}</label>
    </span>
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
