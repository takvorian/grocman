<script setup lang="ts">
import { computed } from 'vue';
import { useRoute } from 'vue-router';
import { shownBreadcrumbKeys } from '@/app/navigation/access';
import { recordTitle } from '@/shared/composables/pageState';
import { useText } from '@/shared/i18n';

/** W00.1: the path to the current page; on narrow screens only its last part, shortened if needed (H2). */
const { t } = useText();
const route = useRoute();
const keys = computed(() => shownBreadcrumbKeys(route));
const record = recordTitle();
</script>

<template>
  <nav class="breadcrumb" :aria-label="t('web.shell.breadcrumb')">
    <ol class="breadcrumb__list">
      <li
        v-for="(key, index) in keys"
        :key="key"
        class="breadcrumb__item"
        :aria-current="index === keys.length - 1 ? 'page' : undefined"
      >
        {{ index === keys.length - 1 ? record ?? t(key) : t(key) }}
      </li>
    </ol>
  </nav>
</template>

<style scoped>
.breadcrumb {
  overflow: hidden;
}

.breadcrumb__list {
  display: flex;
  list-style: none;
  margin: 0;
  padding: 0;
  min-width: 0;
  color: var(--app-text-muted);
}

.breadcrumb__item {
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.breadcrumb__item:not(:last-child) {
  flex: none;
}

.breadcrumb__item + .breadcrumb__item::before {
  content: '›';
  padding: 0 var(--app-space-2);
}

.breadcrumb__item[aria-current='page'] {
  color: var(--app-text);
}

@media (max-width: 639px) {
  .breadcrumb__item:not(:last-child) {
    display: none;
  }

  .breadcrumb__item + .breadcrumb__item::before {
    content: none;
  }
}
</style>
