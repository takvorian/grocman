<script setup lang="ts">
/** The frame of the pages without shell (sign-in, password change, startup failure): one card in the middle. */
defineProps<{ titleId: string }>();
</script>

<template>
  <main class="bare-page">
    <section class="bare-page__card" :aria-labelledby="titleId">
      <slot />
    </section>
  </main>
</template>

<style scoped>
.bare-page {
  display: grid;
  place-items: center;
  min-height: 100vh;
  padding: var(--app-space-4);
  background: var(--app-nav-background);
}

.bare-page__card {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  width: min(100%, 25rem);
  padding: var(--app-space-5);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.bare-page__card :deep(h1) {
  margin: 0;
}

.bare-page__card :deep(p) {
  margin: 0;
}

@media (max-width: 479px) {
  .bare-page {
    padding: var(--app-space-2);
  }

  .bare-page__card {
    padding: var(--app-space-4);
  }
}
</style>
