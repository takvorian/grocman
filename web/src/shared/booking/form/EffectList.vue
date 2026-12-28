<script setup lang="ts">
import { watch } from 'vue';
import { UiLiveRegion, useAnnouncer } from '@/shared/ui';

/**
 * W19, W20: what a booking would do, in sentences made of the server's preview; empty while it is not known. It changes while the
 * user is elsewhere in the form, so it is announced as well; the list itself stays a list.
 */
const props = defineProps<{ sentences: readonly string[]; label: string }>();
const announcer = useAnnouncer();
watch(() => props.sentences.join('. '), (text) => {
  if (text !== '') {
    announcer.announce(text);
  }
}, { immediate: true });
</script>

<template>
  <div>
    <ul v-if="sentences.length > 0" class="effect-list" :aria-label="label">
      <li v-for="sentence in sentences" :key="sentence">{{ sentence }}</li>
    </ul>
    <UiLiveRegion :announcer="announcer" />
  </div>
</template>

<style scoped>
.effect-list {
  margin: 0;
  padding-inline-start: var(--app-space-4);
  overflow-wrap: anywhere;
}
</style>
