<script setup lang="ts">
import { computed } from 'vue';
import Checkbox from 'openvue/checkbox';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';

/**
 * A labelled check box (D10) with the messages of its field below it (W00.7: `aria-invalid`, `aria-describedby`);
 * `labelHidden`: only screen readers get the label (a box in a table row). `blur` lets a form check it when it is left.
 * `hint`: a short text below it, read with it (why it cannot be changed).
 * `invalid` with `describedBy`: its messages stand elsewhere, in the element with that id (one text for a row of boxes).
 */
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  disabled?: boolean;
  errors?: readonly FieldMessage[];
  hint?: string;
  labelHidden?: boolean;
  invalid?: boolean;
  describedBy?: string;
}>(), { disabled: false, errors: () => [], hint: undefined, labelHidden: false, invalid: false, describedBy: undefined });
const emit = defineEmits<{ blur: [] }>();
const checked = defineModel<boolean>({ required: true });
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
const errorsId = computed(() => `${props.id}-errors`);
const hintId = computed(() => `${props.id}-hint`);
const hasErrors = computed(() => props.errors.length > 0);
const isInvalid = computed(() => props.invalid || hasErrors.value);
const inputAttributes = computed(() => ({ 'aria-describedby': [props.hint === undefined ? undefined : hintId.value,
  props.describedBy, hasErrors.value ? errorsId.value : undefined].filter((id) => id !== undefined).join(' ') || undefined }));
</script>

<template>
  <div class="ui-checkbox-field" v-bind="passed">
    <span class="ui-checkbox">
      <Checkbox v-model="checked" :input-id="id" :disabled="disabled" :invalid="isInvalid" binary
        :pt="{ input: inputAttributes }" @blur="emit('blur')" />
      <label :for="id" :class="{ 'visually-hidden': labelHidden }">{{ label }}</label>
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

/* the box loses its fill, but an SVG keeps its own colour, chosen for that fill: the tick would not be seen */
@media (forced-colors: active) {
  .ui-checkbox .p-checkbox-icon {
    forced-color-adjust: auto;
  }

  .ui-checkbox .p-checkbox.p-disabled .p-checkbox-box,
  .ui-checkbox .p-checkbox.p-disabled .p-checkbox-box .p-checkbox-icon {
    border-color: GrayText;
    color: GrayText;
  }
}
</style>
