<script setup lang="ts">
import { computed } from 'vue';
import type { Ref as RecordRef } from '@/api';
import { UiColorMarker } from '@/shared/ui';
import type { State } from './statesApi';

/**
 * W09.1: the state an action proposes, in its colour; the contract names it only, so the colour comes from `states`. A
 * name too long for its place is cut off and stands in the tooltip.
 */
const props = defineProps<{ state: RecordRef; states: readonly State[] | undefined }>();
const color = computed(() => props.states?.find(({ id }) => id === props.state.id)?.color ?? '');
</script>

<template>
  <span class="proposed-state" :title="state.name"><UiColorMarker :color="color" :label="state.name" /></span>
</template>

<style scoped>
.proposed-state {
  display: block;
}
</style>
