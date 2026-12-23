<script setup lang="ts">
/** An explanation that belongs to a page (slot); `placeholder`: it stands where a chosen record would be shown. */
defineProps<{ placeholder?: boolean }>();
defineSlots<{ default: () => unknown }>();
</script>

<template>
  <p class="page-note" :class="{ 'page-note--placeholder': placeholder }"><slot /></p>
</template>

<style scoped>
.page-note {
  margin: 0;
  padding: var(--app-space-3);
  color: var(--app-text);
  background: var(--app-surface);
  border-left: 4px solid var(--app-nav-marker);
  border-radius: var(--app-radius);
}

.page-note--placeholder {
  padding: var(--app-space-5);
  color: var(--app-text-muted);
  text-align: center;
  border: 1px dashed var(--app-border-strong);
}
</style>
