<script setup lang="ts">
import { computed, ref, useTemplateRef, watch } from 'vue';
import InputText from 'openvue/inputtext';
import { isHexColor } from './color';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';

/**
 * A colour as `#RRGGBB` (W22.2: "Farbwähler"): the browser's own colour picker (keyboard and screen reader as the
 * browser offers them) next to a text field with the hex value, which can be typed or pasted. Both edit the same value;
 * the picker writes upper case (`#C0392B`). The text field carries the label and the messages; the picker has an
 * accessible name of its own (`pickerLabel`). A value that is not yet a colour leaves the picker at its last colour
 * (black at first); checking the format is the form's rule. `blur` comes when the focus leaves both.
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  /** Accessible name of the colour picker ("Pick a colour"). */
  pickerLabel: string;
  errors?: readonly FieldMessage[];
  hint?: string;
  disabled?: boolean;
}>(), { errors: () => [], hint: undefined, disabled: false });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<string>({ required: true });
const passed = usePassedAttributes();
const root = useTemplateRef<HTMLElement>('root');
/** The browser's colour input takes only lower-case `#rrggbb`. */
const FALLBACK = '#000000';
const MAX_LENGTH = 7;
const lastColor = ref(FALLBACK);
watch(value, (current) => {
  if (isHexColor(current)) {
    lastColor.value = current.toLowerCase();
  }
}, { immediate: true });
const errorsId = computed(() => `${props.id}-errors`);
const hintId = computed(() => `${props.id}-hint`);
const invalid = computed(() => props.errors.length > 0);
const describedBy = computed(() => [props.hint === undefined ? undefined : hintId.value,
  invalid.value ? errorsId.value : undefined].filter((id) => id !== undefined).join(' ') || undefined);

function picked(event: Event): void {
  value.value = (event.target as HTMLInputElement).value.toUpperCase();
}

function focusLeft(event: FocusEvent): void {
  if (!(event.relatedTarget instanceof Node && root.value?.contains(event.relatedTarget) === true)) {
    emit('blur');
  }
}
</script>

<template>
  <div ref="root" v-bind="passed" class="ui-color-field" @focusout="focusLeft">
    <label :for="props.id">{{ props.label }}</label>
    <span class="ui-color-field__row">
      <input
        class="ui-color-field__picker"
        type="color"
        :value="lastColor"
        :aria-label="props.pickerLabel"
        :disabled="props.disabled"
        @input="picked"
      />
      <InputText
        :id="props.id"
        v-model="value"
        class="ui-color-field__text"
        autocomplete="off"
        autocapitalize="off"
        :spellcheck="false"
        :maxlength="MAX_LENGTH"
        :disabled="props.disabled"
        :invalid="invalid"
        :aria-invalid="invalid ? 'true' : undefined"
        :aria-describedby="describedBy"
      />
    </span>
    <small v-if="props.hint !== undefined" :id="hintId" class="ui-field-hint">{{ props.hint }}</small>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style>
.ui-color-field {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.ui-color-field > label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.ui-color-field__row {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
}

/* Q-UX-1 (tablets): large enough for a finger; the frame shows the colour on any background. */
.ui-color-field__picker {
  flex: none;
  width: 2.75rem;
  height: 2.75rem;
  padding: 0.1875rem;
  cursor: pointer;
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: 6px;
}

.ui-color-field__text {
  width: 8rem;
  font-variant-numeric: tabular-nums;
}
</style>
