<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, provide, ref, useTemplateRef } from 'vue';
import { PINNED_PLACE } from './pinnedPanel';

/**
 * Q-UX-1: a list (slot `list`) with the chosen record beside it (slot `panel`): side by side where both fit (the list
 * takes the larger share), one above the other below (768 px tablets). When the second column is a long list itself,
 * its panel goes into a `<PinnedPanel>`: it then stands below the first list, and both stay in view while the second
 * column scrolls; where the height is short, the first list scrolls in its own area.
 */
defineProps<{
  /** Both columns take the same share: two lists side by side, or a panel as wide as its list (W10). */
  equal?: boolean;
}>();
defineSlots<{ list: () => unknown; panel: () => unknown }>();

/** The media query of the styles below. */
const SIDE_BY_SIDE = '(min-width: 80rem)';
const sideBySide = ref(false);
const place = useTemplateRef<HTMLElement>('place');
const panels = ref(0);
const pinned = computed(() => sideBySide.value && panels.value > 0);

provide(PINNED_PLACE, {
  target: computed(() => (sideBySide.value ? place.value : null)),
  occupy() {
    panels.value += 1;
    return () => {
      panels.value -= 1;
    };
  },
});

let query: MediaQueryList | undefined;
function follow(): void {
  sideBySide.value = query?.matches === true;
}
onMounted(() => {
  query = window.matchMedia(SIDE_BY_SIDE);
  query.addEventListener('change', follow);
  follow();
});
onBeforeUnmount(() => query?.removeEventListener('change', follow));
</script>

<template>
  <div class="list-and-panel" :class="{ 'list-and-panel--equal': equal }">
    <div class="list-and-panel__column" :class="{ 'list-and-panel__column--pinned': pinned }">
      <div class="list-and-panel__first"><slot name="list" /></div>
      <div v-show="pinned" ref="place" tabindex="-1" data-focus-home></div>
    </div>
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

.list-and-panel__first {
  display: contents;
}

/*
 * Room for what stands above the columns while the page is at its top (header, title). The padding of both scrolling
 * areas leaves room for the focus rings, which they would cut off; the margins take it back.
 */
.list-and-panel__column--pinned {
  position: sticky;
  top: var(--app-space-4);
  max-height: calc(100vh - 9rem);
  padding: var(--app-space-1);
  margin: calc(-1 * var(--app-space-1));
  overflow-y: auto;
}

.list-and-panel__column--pinned .list-and-panel__first {
  display: block;
  flex: 0 1 auto;
  min-height: 10rem;
  padding: var(--app-space-1);
  margin: calc(-1 * var(--app-space-1));
  overflow-y: auto;
}
</style>
