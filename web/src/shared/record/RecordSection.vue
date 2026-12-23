<script setup lang="ts">
import { computed, useId, useTemplateRef } from 'vue';
import SectionHead from './SectionHead.vue';

/**
 * W08: one of several lists of a page with all that belongs to it – heading, actions of the part (slot `actions`), then
 * the list, its panel and its dialog. It takes the focus when the control an action started from is gone (Q-UX-1).
 */
defineProps<{ title: string }>();
defineSlots<{ default: () => unknown; actions?: () => unknown }>();
const headingId = useId();
const head = useTemplateRef<InstanceType<typeof SectionHead>>('head');
defineExpose({ heading: computed(() => head.value?.heading ?? null) });
</script>

<template>
  <div class="record-section" role="group" :aria-labelledby="headingId" tabindex="-1" data-focus-home>
    <SectionHead :id="headingId" ref="head" :title="title">
      <template v-if="$slots.actions" #default><slot name="actions" /></template>
    </SectionHead>
    <slot />
  </div>
</template>

<style scoped>
.record-section {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
