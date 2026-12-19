<script setup lang="ts">
import { defineAsyncComponent } from 'vue';
import type { ChoiceOption } from './choice';

/** A drop-down choice (D10) for longer option lists; `label` is its accessible name. */
const Select = defineAsyncComponent(() => import('openvue/select'));
defineProps<{ modelValue: string; options: readonly ChoiceOption[]; label: string }>();
const emit = defineEmits<{ 'update:modelValue': [value: string] }>();

function choose(value: unknown): void {
  if (typeof value === 'string') {
    emit('update:modelValue', value);
  }
}
</script>

<template>
  <Select
    class="ui-select"
    :model-value="modelValue"
    :options="[...options]"
    option-value="value"
    option-label="label"
    :aria-label="label"
    size="small"
    @update:model-value="choose"
  />
</template>
