<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue';
import { useText } from '@/shared/i18n';
import { LOADING_INDICATOR_DELAY_MS } from './startupLoading';

/**
 * N6: from the first paint until the start is decided (session, languages, texts): a neutral page in the colours of
 * the sign-in page, so neither it nor the start-up failure page jumps in. The progress indicator appears only after
 * {@link LOADING_INDICATOR_DELAY_MS}, so a fast start shows nothing; its name is a built-in text.
 */
const { t } = useText();
const visible = ref(false);
let timer: ReturnType<typeof setTimeout> | undefined;

onMounted(() => {
  timer = setTimeout(() => {
    visible.value = true;
  }, LOADING_INDICATOR_DELAY_MS);
});
onBeforeUnmount(() => clearTimeout(timer));
</script>

<template>
  <div class="startup-loading" aria-busy="true">
    <div v-if="visible" class="startup-loading__indicator" role="status" :aria-label="t('web.login.system.loading')">
      <span class="startup-loading__spinner" aria-hidden="true"></span>
    </div>
  </div>
</template>

<style scoped>
.startup-loading {
  display: grid;
  place-items: center;
  min-height: 100vh;
  background: var(--app-nav-background);
}

.startup-loading__spinner {
  display: block;
  width: 2.5rem;
  height: 2.5rem;
  border: 0.25rem solid var(--app-border);
  border-top-color: var(--app-nav-text);
  border-radius: 50%;
  animation: startup-loading-turn 0.9s linear infinite;
}

@media (prefers-reduced-motion: reduce) {
  .startup-loading__spinner {
    animation-duration: 3s;
  }
}

@keyframes startup-loading-turn {
  to {
    transform: rotate(1turn);
  }
}
</style>
