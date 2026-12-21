<script setup lang="ts">
import { onMounted, ref } from 'vue';
import type { RouteLocationRaw } from 'vue-router';
import { useText } from '@/shared/i18n';

/**
 * W00.7: an edit page whose record does not exist (any more) – a stale link, or deleted meanwhile; see
 * `useRoutedRecord`. In place of the page: the heading, one sentence and the way back to the list (`to`). The focus,
 * if it went with the replaced page, moves to the heading, as on a new page.
 */
defineProps<{ to: RouteLocationRaw }>();
const { t } = useText();
const heading = ref<HTMLElement | null>(null);

onMounted(() => {
  const active = document.activeElement;
  if (active === null || active === document.body || !active.isConnected) {
    heading.value?.focus();
  }
});
</script>

<template>
  <section class="record-gone">
    <h1 ref="heading" tabindex="-1" class="record-gone__title">{{ t('web.record.gone.title') }}</h1>
    <p class="record-gone__text">{{ t('web.record.gone.text') }}</p>
    <RouterLink :to="to">{{ t('web.record.gone.back') }}</RouterLink>
  </section>
</template>

<style scoped>
.record-gone {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-3);
}

.record-gone__title {
  margin: 0;
}

.record-gone__text {
  margin: 0;
}
</style>
