<script setup lang="ts">
import { computed } from 'vue';
import { webAddress } from './webAddress';

/**
 * A page outside the application, opened in a tab of its own that does not learn where the user came from. The text (default
 * slot) stands without a link if `address` is no web address (`webAddress`).
 */
const props = defineProps<{ address: string }>();
defineSlots<{ default: () => unknown }>();
const target = computed(() => webAddress(props.address));
</script>

<template>
  <a v-if="target !== undefined" :href="target" target="_blank" rel="noopener noreferrer"><slot /></a>
  <span v-else><slot /></span>
</template>
