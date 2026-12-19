<script setup lang="ts">
import type { FieldError } from '@/api';

/** W00.7: the server's messages for one field, shown at the field (plain text, D20). */
defineProps<{ id: string; errors: readonly FieldError[] }>();
</script>

<template>
  <ul v-if="errors.length > 0" :id="id" class="field-errors" role="alert">
    <li v-for="error in errors" :key="error.code">{{ error.message }}</li>
  </ul>
</template>
