<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, watch } from 'vue';
import type { RouteLocationRaw } from 'vue-router';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { showPageState } from '@/shared/composables/pageState';
import { textKey, useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import type { RoutedRecord } from './routedRecord';

/**
 * W00.7: an edit page whose record is unavailable (see `useRoutedRecord`), in place of the page: the heading, one
 * sentence and the way back to the list (`to`). Gone: "not found". Failed: "could not be loaded" with "try again".
 * The heading is also the end of the breadcrumb and the document title (`showPageState`). The focus, if it went with
 * the replaced page, moves to the heading, as on a new page; after "try again" to that of the page now shown.
 */
const props = defineProps<{ record: RoutedRecord; to: RouteLocationRaw }>();
const { t } = useText();
const heading = ref<HTMLElement | null>(null);
const failed = computed(() => props.record.state.value === 'failed');
const texts = computed(() => (failed.value
  ? { title: textKey('web.record.failed.title'), text: textKey('web.record.failed.text') }
  : { title: textKey('web.record.gone.title'), text: textKey('web.record.gone.text') }));

let hideState = () => undefined as void;
watch(() => texts.value.title, (title) => {
  hideState();
  hideState = showPageState(title);
  void nextTick(() => {
    const active = document.activeElement;
    if (active === null || active === document.body || !active.isConnected) {
      heading.value?.focus();
    }
  });
}, { immediate: true });
onUnmounted(() => hideState());
</script>

<template>
  <section class="record-unavailable">
    <h1 ref="heading" tabindex="-1" class="record-unavailable__title">{{ t(texts.title) }}</h1>
    <p class="record-unavailable__text">{{ t(texts.text) }}</p>
    <div class="record-unavailable__actions">
      <UiButton v-if="failed" variant="secondary" icon="reload" :label="t('web.record.failed.retry')"
        @click="keepingFocus(() => record.retry())" />
      <RouterLink :to="to">{{ t('web.record.gone.back') }}</RouterLink>
    </div>
  </section>
</template>

<style scoped>
.record-unavailable {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-3);
}

.record-unavailable__title,
.record-unavailable__text {
  margin: 0;
}

.record-unavailable__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-4);
}
</style>
