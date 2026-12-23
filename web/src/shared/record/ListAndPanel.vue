<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue';

/**
 * Q-UX-1: a list (slot `list`) with the chosen record beside it (slot `panel`): side by side where both fit (the list
 * takes the larger share), one above the other below (768 px tablets).
 *
 * W10.3: side by side, the panel stays in view while a longer list scrolls. One that does not fit into the window
 * scrolls with the page instead, so that its last control can be reached; no area scrolls in itself, which would cut
 * off the popups in it (column chooser). The width of the window changes only the styles, nothing moves in the page.
 */
defineProps<{
  /** Both columns take the same share: two lists side by side, or a panel as wide as its list. */
  equal?: boolean;
}>();
defineSlots<{ list: () => unknown; panel: () => unknown }>();

/** Room above the panel (`top` below) and for a notice under it, in px. */
const ROOM = 88;
const panel = useTemplateRef<HTMLElement>('panel');
const fits = ref(true);

/**
 * A panel that grows too tall while the user is in it (messages at its fields) goes back to its place at the top of
 * the list: the page follows with the field that has the focus.
 */
function measure(): void {
  const column = panel.value;
  if (column === null) {
    return;
  }
  const fitted = fits.value;
  fits.value = column.offsetHeight + ROOM <= window.innerHeight;
  if (fitted && !fits.value) {
    column.classList.remove('list-and-panel__column--follows'); // now, not with the next update: the place counts below
    const active = document.activeElement;
    if (active !== null && column.contains(active)) {
      active.scrollIntoView({ block: 'nearest' });
    }
  }
}

let observer: ResizeObserver | undefined;
onMounted(() => {
  observer = new ResizeObserver(measure);
  if (panel.value !== null) {
    observer.observe(panel.value);
  }
  window.addEventListener('resize', measure);
});
onBeforeUnmount(() => {
  observer?.disconnect();
  window.removeEventListener('resize', measure);
});
</script>

<template>
  <div class="list-and-panel" :class="{ 'list-and-panel--equal': equal }">
    <div class="list-and-panel__column"><slot name="list" /></div>
    <div ref="panel" class="list-and-panel__column" :class="{ 'list-and-panel__column--follows': fits }">
      <slot name="panel" />
    </div>
  </div>
</template>

<style scoped>
.list-and-panel {
  display: grid;
  gap: var(--app-space-4);
  align-items: start;
}

.list-and-panel__column {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}

@media (min-width: 80rem) {
  .list-and-panel {
    grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
  }

  .list-and-panel--equal {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .list-and-panel__column--follows {
    position: sticky;
    top: var(--app-space-4);
  }
}
</style>
