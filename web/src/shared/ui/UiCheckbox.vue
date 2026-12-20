<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import Checkbox from 'openvue/checkbox';

/** A labelled check box (D10); `blur` lets a form check it when it is left. */
withDefaults(defineProps<{ id: string; label: string; disabled?: boolean }>(), { disabled: false });
const emit = defineEmits<{ blur: [] }>();
const checked = defineModel<boolean>({ required: true });
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <span class="ui-checkbox" v-bind="passed">
    <Checkbox v-model="checked" :input-id="id" :disabled="disabled" binary @blur="emit('blur')" />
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
