<script setup lang="ts">
/**
 * W02: one part of the start page under a heading of its own; `actions` stand beside the heading. It takes the focus when a
 * control inside it has gone (`data-focus-home`); `id` names it for that.
 */
defineProps<{ id: string; title: string }>();
defineSlots<{ default: () => unknown; actions?: () => unknown }>();
</script>

<template>
  <section :id="id" class="home-panel" tabindex="-1" data-focus-home :aria-labelledby="`${id}-title`">
    <div class="home-panel__head">
      <h2 :id="`${id}-title`">{{ title }}</h2>
      <slot name="actions" />
    </div>
    <slot />
  </section>
</template>

<style scoped>
.home-panel {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-2);
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.home-panel > * {
  max-width: 100%;
}

.home-panel__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-2);
  width: 100%;
}

.home-panel__head h2 {
  margin: 0;
  font-size: 1.0625rem;
}

.home-panel :slotted(p) {
  margin: 0;
}

.home-panel :slotted(.home-wide) {
  width: 100%;
}
</style>
