<script setup lang="ts">
import Checkbox from 'openvue/checkbox';

/** A labelled check box (D10). */
defineProps<{ id: string; label: string }>();
const checked = defineModel<boolean>({ required: true });
</script>

<template>
  <span class="ui-checkbox">
    <Checkbox v-model="checked" :input-id="id" binary />
    <label :for="id">{{ label }}</label>
  </span>
</template>

<style>
.ui-checkbox {
  display: inline-flex;
  align-items: center;
  gap: var(--app-space-2);
}
</style>
