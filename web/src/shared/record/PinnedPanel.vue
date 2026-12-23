<script setup lang="ts">
import { computed, inject, onScopeDispose } from 'vue';
import { PINNED_PLACE } from './pinnedPanel';

/**
 * W10.3: the panel of a list in the second column of `ListAndPanel` that is too long to stand above its panel (an order
 * without pages). Side by side, the panel stands in the first column and stays in view while the list scrolls; one
 * above the other, it stays where it is written, below its list. Changing the width of the window moves it and keeps
 * its state (the input of a form).
 */
defineSlots<{ default: () => unknown }>();
const place = inject(PINNED_PLACE, undefined);
const target = computed(() => place?.target.value ?? null);
if (place !== undefined) {
  onScopeDispose(place.occupy());
}
</script>

<template>
  <Teleport :to="target" :disabled="target === null"><slot /></Teleport>
</template>
