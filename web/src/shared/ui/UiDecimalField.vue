<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { decimalToInput, isCanonicalDecimal, NOT_A_DECIMAL, parseDecimalInput } from '@/shared/format';
import { useText } from '@/shared/i18n';
import type { FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';
import UiTextField from './UiTextField.vue';

/**
 * W00.7: an amount, factor or price typed in the user's language (de `1.234,5`, en `1,234.5`; groups only in proper
 * groups of three). The value is a canonical decimal (`'1234.5'`), `''` when empty, `NOT_A_DECIMAL` while the text
 * is no number; the form's `decimal({ fractionDigits, min, max })` rule checks it (more decimals are an error, never
 * rounded). `fractionDigits` and `min` choose the phone keyboard (no minus key when negatives are not allowed).
 * Convert with `toApiNumber` / `fromApiNumber` (`@/shared/format`).
 */
defineOptions({ inheritAttrs: false });
/** `hint`: like UiTextField. */
defineSlots<{ hint?: () => unknown }>();
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  /** Language of the label (like UiTextField). */
  labelLang?: string | undefined;
  fractionDigits: number;
  min?: number;
  max?: number;
  errors?: readonly FieldMessage[];
  hint?: string;
  required?: boolean;
  disabled?: boolean;
}>(), { labelLang: undefined, min: undefined, max: undefined, errors: () => [], hint: undefined, required: false, disabled: false });
const emit = defineEmits<{ blur: [] }>();
const value = defineModel<string>({ required: true });
const passed = usePassedAttributes();
const { locale } = useText();

/** The value as the user edits it; kept as typed while it is no number. */
function shown(canonical: string): string {
  return isCanonicalDecimal(canonical) ? decimalToInput(locale.value, canonical) : '';
}

const text = ref(shown(value.value));
let emitted = value.value;
watch(value, (next) => {
  if (next !== emitted) {
    emitted = next;
    text.value = shown(next);
  }
});
watch(locale, () => {
  if (emitted !== NOT_A_DECIMAL) {
    text.value = shown(emitted);
  }
});

function typed(next: string): void {
  text.value = next;
  const parsed = parseDecimalInput(locale.value, next);
  emitted = parsed === null ? '' : parsed ?? NOT_A_DECIMAL;
  value.value = emitted;
}

const inputmode = computed(() => {
  if (props.min === undefined || props.min < 0) {
    return 'text'; // phone keyboards for numbers have no minus key
  }
  return props.fractionDigits === 0 ? 'numeric' : 'decimal';
});
</script>

<template>
  <UiTextField
    v-bind="passed"
    :id="props.id"
    :label="props.label"
    :label-lang="props.labelLang"
    :model-value="text"
    :inputmode="inputmode"
    :errors="props.errors"
    :hint="props.hint"
    :required="props.required"
    :disabled="props.disabled"
    autocomplete="off"
    @update:model-value="typed"
    @blur="emit('blur')"
  >
    <template v-if="$slots.hint !== undefined" #hint><slot name="hint" /></template>
  </UiTextField>
</template>
