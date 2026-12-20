<script setup lang="ts">
import { usePassedAttributes } from './passedAttributes';

/**
 * The head of every list and edit page (W00.6, W00.7), so that all pages look alike: the title (the page's `h1`) and
 * on the right the page's actions – secondary ones first, the primary action (`UiButton` variant `primary`) last.
 * Below 768 px the actions wrap under the title.
 */
defineProps<{ title: string }>();
defineOptions({ inheritAttrs: false });
const passed = usePassedAttributes();
</script>

<template>
  <header v-bind="passed" class="ui-page-header">
    <h1 class="ui-page-header__title">{{ title }}</h1>
    <div v-if="$slots.actions" class="ui-page-header__actions"><slot name="actions" /></div>
  </header>
</template>

<style>
.ui-page-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-3);
  margin-bottom: var(--app-space-4);
}

.ui-page-header__title {
  margin: 0;
}

.ui-page-header__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}
</style>
