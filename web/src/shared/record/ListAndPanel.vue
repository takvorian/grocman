<script setup lang="ts">
/**
 * Q-UX-1: a list (slot `list`) with the chosen record beside it (slot `panel`): side by side where both fit (the list
 * takes the larger share), one above the other below (768 px tablets).
 */
defineProps<{
  /** Both columns take the same share: two lists side by side, or a panel as wide as its list (W10). */
  equal?: boolean;
}>();
defineSlots<{ list: () => unknown; panel: () => unknown }>();
</script>

<template>
  <div class="list-and-panel" :class="{ 'list-and-panel--equal': equal }">
    <div class="list-and-panel__column"><slot name="list" /></div>
    <div class="list-and-panel__column"><slot name="panel" /></div>
  </div>
</template>

<style scoped>
.list-and-panel {
  display: grid;
  gap: var(--app-space-4);
  align-items: start;
}

@media (min-width: 80rem) {
  .list-and-panel {
    grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
  }

  .list-and-panel--equal {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.list-and-panel__column {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}
</style>
