<script setup lang="ts">
import { computed } from 'vue';
import InputText from 'openvue/inputtext';
import FieldErrors, { type FieldMessage } from './FieldErrors.vue';

/**
 * A labelled single-line input with the messages of its field below it (W00.7: server field errors at the field).
 * Further attributes (`autocomplete`, `autocapitalize`, `spellcheck`, …) go to the input element.
 */
defineOptions({ inheritAttrs: false });
const props = withDefaults(defineProps<{
  id: string;
  label: string;
  type?: 'text' | 'password';
  errors?: readonly FieldMessage[];
}>(), { type: 'text', errors: () => [] });
const value = defineModel<string>({ required: true });
const errorsId = computed(() => `${props.id}-errors`);
const invalid = computed(() => props.errors.length > 0);
</script>

<template>
  <div class="ui-text-field">
    <label :for="props.id">{{ props.label }}</label>
    <InputText
      v-bind="$attrs"
      :id="props.id"
      v-model="value"
      :type="props.type"
      fluid
      :invalid="invalid"
      :aria-invalid="invalid ? 'true' : undefined"
      :aria-describedby="invalid ? errorsId : undefined"
    />
    <FieldErrors :id="errorsId" :errors="props.errors" />
  </div>
</template>

<style>
.ui-text-field {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.ui-text-field > label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}
</style>
