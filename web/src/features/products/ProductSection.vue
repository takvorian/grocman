<script setup lang="ts">
import { useId } from 'vue';

/** W04.2: one group of the master data of a product, with its heading. */
defineProps<{ title: string }>();
defineSlots<{ default: () => unknown }>();
const headingId = useId();
</script>

<template>
  <section class="product-section" :aria-labelledby="headingId" tabindex="-1" data-focus-home>
    <h2 :id="headingId" class="product-section__heading">{{ title }}</h2>
    <slot />
  </section>
</template>

<style scoped>
.product-section {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
  padding: var(--app-space-4);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.product-section__heading {
  margin: 0;
  font-size: 1.125rem;
}
</style>
