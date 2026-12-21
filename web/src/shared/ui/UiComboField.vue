<script setup lang="ts">
import { computed } from 'vue';
import type { ChoiceOption } from './choice';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';
import './nativeInput.css';

/**
 * A labelled text input with suggestions for long lists (time zones, currencies): the browser's own combo box
 * (`input` + `datalist`), which filters while typing, works with keyboard and screen reader and costs no bundle
 * size. The value is the option's `value` or whatever the user typed (the server checks it), so values the list does
 * not hold (historic currencies, time-zone aliases) stay possible. Option labels are shown next to the values.
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  options: readonly ChoiceOption[];
  errors?: readonly FieldMessage[];
  hint?: string;
  required?: boolean;
  disabled?: boolean;
}>(), { errors: () => [], hint: undefined, required: false, disabled: false });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<string>({ required: true });
const passed = usePassedAttributes();
const listId = computed(() => `${props.id}-options`);
const errorsId = computed(() => `${props.id}-errors`);
const hintId = computed(() => `${props.id}-hint`);
const invalid = computed(() => props.errors.length > 0);
const describedBy = computed(() => [props.hint === undefined ? undefined : hintId.value,
  invalid.value ? errorsId.value : undefined].filter((id) => id !== undefined).join(' ') || undefined);

function typed(event: Event): void {
  value.value = (event.target as HTMLInputElement).value.trim();
}
</script>

<template>
  <div class="ui-text-field">
    <label :for="props.id">{{ props.label }}</label>
    <input
      v-bind="passed"
      :id="props.id"
      class="ui-native-input"
      :class="{ 'ui-native-input--invalid': invalid }"
      type="text"
      :value="value"
      :list="listId"
      autocomplete="off"
      autocapitalize="off"
      :spellcheck="false"
      :required="props.required"
      :disabled="props.disabled"
      :aria-invalid="invalid ? 'true' : undefined"
      :aria-describedby="describedBy"
      @change="typed"
      @input="typed"
      @blur="emit('blur')"
    >
    <datalist :id="listId">
      <option v-for="option in props.options" :key="option.value" :value="option.value" :label="option.label" />
    </datalist>
    <small v-if="props.hint !== undefined" :id="hintId" class="ui-field-hint">{{ props.hint }}</small>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

