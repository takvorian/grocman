<script setup lang="ts">
import { computed, useTemplateRef, watch } from 'vue';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';
import { usePassedAttributes } from './passedAttributes';

/**
 * A labelled file choice (D10, W25.4): the browser's own file input, which every keyboard and screen reader handles,
 * with a hint (types and size) and the messages of its field. `accept` only preselects in the browser's dialog; the
 * page still checks what it gets. The value is the chosen file or `null`; setting `null` empties the browser's input,
 * too, so that the same file can be chosen again.
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  /** File types offered in the dialog: extensions and media types, `.properties,.json,text/plain`. */
  accept?: string;
  hint?: string;
  errors?: readonly FieldMessage[];
  disabled?: boolean;
}>(), { accept: undefined, hint: undefined, errors: () => [], disabled: false });
const file = defineModel<File | null>({ required: true });
const input = useTemplateRef<HTMLInputElement>('input');
const errorsId = computed(() => `${props.id}-errors`);
const hintId = computed(() => `${props.id}-hint`);
const invalid = computed(() => props.errors.length > 0);
const describedBy = computed(() => [props.hint === undefined ? undefined : hintId.value,
  invalid.value ? errorsId.value : undefined].filter((id) => id !== undefined).join(' ') || undefined);
const passed = usePassedAttributes();

watch(file, (current) => {
  if (current === null && input.value !== null) {
    input.value.value = '';
  }
});

function chosen(event: Event): void {
  file.value = (event.target as HTMLInputElement).files?.[0] ?? null;
}
</script>

<template>
  <div class="ui-text-field">
    <label :for="props.id">{{ props.label }}</label>
    <input
      v-bind="passed"
      :id="props.id"
      ref="input"
      class="ui-file-field"
      type="file"
      :accept="props.accept"
      :disabled="props.disabled"
      :aria-invalid="invalid ? 'true' : undefined"
      :aria-describedby="describedBy"
      @change="chosen"
    />
    <small v-if="props.hint !== undefined" :id="hintId" class="ui-field-hint">{{ props.hint }}</small>
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style>
.ui-file-field {
  max-width: 100%;
  padding: var(--app-space-2);
  font: inherit;
  color: var(--app-text);
  background: var(--app-surface);
  border: 1px solid var(--app-border-strong);
  border-radius: var(--app-radius);
}

.ui-file-field[aria-invalid='true'] {
  border-color: var(--app-error);
}
</style>
