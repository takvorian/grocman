<script setup lang="ts">
import { computed } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRoute } from 'vue-router';
import { breadcrumbKeys } from '@/app/navigation/access';

/** W00.1: the path to the current page. */
const { t } = useI18n();
const route = useRoute();
const keys = computed(() => breadcrumbKeys(route));
</script>

<template>
  <nav class="breadcrumb" :aria-label="t('web.shell.breadcrumb')">
    <ol class="breadcrumb__list">
      <li v-for="(key, index) in keys" :key="key" :aria-current="index === keys.length - 1 ? 'page' : undefined">
        {{ t(key) }}
      </li>
    </ol>
  </nav>
</template>

<style scoped>
.breadcrumb__list {
  display: flex;
  flex-wrap: wrap;
  list-style: none;
  margin: 0;
  padding: 0;
  color: var(--app-text-muted);
}

.breadcrumb__list li + li::before {
  content: '›';
  padding: 0 var(--app-space-2);
}

.breadcrumb__list li[aria-current='page'] {
  color: var(--app-text);
}
</style>
