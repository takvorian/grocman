<script setup lang="ts">
import PartNotices from './PartNotices.vue';
import { useFollowUps } from './followUps';

/**
 * W05.6: what the dialog of a new product has left open when it closed, on the page below it, where it can still be tried
 * again. The next dialog takes it over.
 */
const followUps = useFollowUps({ handsOver: () => true });
</script>

<template>
  <div v-if="followUps.missing.value.length > 0 || followUps.completed.value.length > 0" class="parts-left">
    <PartNotices :follow-ups="followUps" />
  </div>
</template>

<style scoped>
.parts-left {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  margin-bottom: var(--app-space-4);
}
</style>
