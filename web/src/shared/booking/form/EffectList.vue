<script setup lang="ts">
import { watch } from 'vue';
import { UiLiveRegion, useAnnouncer } from '@/shared/ui';

/**
 * W19, W20: what a booking would do, in sentences made of the server's preview; empty while it is not known. It changes while the
 * user is elsewhere in the form, so it is announced as well; the list itself stays a list.
 */
const props = defineProps<{ sentences: readonly string[]; label: string }>();
const announcer = useAnnouncer();
/** Some texts end with a full stop, others with none. */
const ended = (sentence: string): string => (/[.!?]$/.test(sentence) ? sentence : `${sentence}.`);
watch(() => props.sentences.map(ended).join(' '), (text) => {
  if (text === '') {
    announcer.clear(); // what is no longer known is not left behind for whoever reads the page with a screen reader
  } else {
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
  /* the marks stay inside: the actions of a dialog cover the content below them only as wide as that is */
  padding-inline-start: 1.5rem;
  overflow-wrap: anywhere;
}
</style>
