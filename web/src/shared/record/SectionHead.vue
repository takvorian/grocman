<script setup lang="ts">
import { useTemplateRef } from 'vue';

/** The heading of a part of a page (`h2`; its `id` names the section) with the actions of that part (slot). */
defineProps<{ id: string; title: string }>();
defineSlots<{ default?: () => unknown }>();
const heading = useTemplateRef<HTMLElement>('heading');
/** The heading takes the focus when the user is led to this part (W00.2). */
defineExpose({ heading });
</script>

<template>
  <div class="section-head">
    <h2 :id="id" ref="heading" tabindex="-1" class="section-head__title">{{ title }}</h2>
    <div v-if="$slots.default" class="section-head__actions"><slot /></div>
  </div>
</template>

<style scoped>
.section-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-3);
}

.section-head__title {
  margin: 0;
  scroll-margin-top: var(--app-space-5);
  overflow-wrap: anywhere;
  font-size: 1.125rem;
}

.section-head__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}
</style>
