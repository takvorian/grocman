<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
/** A message about one field: from the server (`errors[]` of a problem) or from the form itself. */
export interface FieldMessage {
  code: string;
  message: string;
}

/** W00.7: the messages of one field, shown at the field (plain text, D20). */
defineProps<{ id: string; errors: readonly FieldMessage[] }>();
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <ul v-if="errors.length > 0" v-bind="passed" :id="id" class="field-errors" role="alert">
    <!-- the same code may come twice (two rules of one kind), so the position is part of the key (H10) -->
    <li v-for="(error, index) in errors" :key="`${index}-${error.code}`">{{ error.message }}</li>
  </ul>
</template>
