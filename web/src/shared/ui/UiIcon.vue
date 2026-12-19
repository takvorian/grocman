<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';
import { computed } from 'vue';
import { ICONS, type IconName } from './icons';

/** An icon (D10); decorative: the meaning is always in a text or an accessible name next to it. */
const props = defineProps<{ name: IconName }>();
const style = computed(() => ({ '--ui-icon': `url("${ICONS[props.name]}")` }));
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <span class="ui-icon" v-bind="passed" :data-icon="name" :style="style" aria-hidden="true"></span>
</template>

<style>
.ui-icon {
  display: inline-block;
  flex: none;
  width: 1.125rem;
  height: 1.125rem;
  background-color: currentColor;
  mask: var(--ui-icon) center / contain no-repeat;
}
</style>
