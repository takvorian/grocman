<script setup lang="ts">
import type { Announcer } from './announcer';

/**
 * M1-W0 (3): a live region that is not seen, for what only screen-reader users need to hear (the result of a list
 * load, the steps of a keyboard move). Texts come from an announcer (`useAnnouncer()`); `polite` waits until the
 * screen reader is idle, `assertive` interrupts (for the direct result of a key press). A visible message (a saved
 * notice, an error) belongs in its own visible status region instead.
 */
withDefaults(defineProps<{ announcer: Announcer; politeness?: 'polite' | 'assertive' }>(), { politeness: 'polite' });
</script>

<template>
  <p class="visually-hidden" :role="politeness === 'polite' ? 'status' : undefined" :aria-live="politeness"
    aria-atomic="true">{{ announcer.text.value }}</p>
</template>
