<script setup lang="ts" generic="R">
import type { ChosenRecord } from './chosenRecord';

/** W07.1: the name of a listed record (slot) as the link that shows it beside the list; the chosen one is marked. */
defineProps<{ chosen: ChosenRecord<R>; recordId: number }>();
defineSlots<{ default: () => unknown }>();
</script>

<template>
  <RouterLink :to="chosen.linkTo(recordId)" :aria-current="recordId === chosen.id.value ? 'true' : undefined"
    class="record-link" @click.exact="chosen.revealAgain(recordId)">
    <slot />
  </RouterLink>
</template>

<style scoped>
.record-link[aria-current='true'] {
  font-weight: 700;
  text-decoration-thickness: 2px;
}
</style>
