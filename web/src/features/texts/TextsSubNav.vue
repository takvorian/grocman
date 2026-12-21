<script setup lang="ts">
import { useText } from '@/shared/i18n';

/** W25: between the text table and the languages; the current page is marked (`aria-current`). */
const { t } = useText();
</script>

<template>
  <nav class="texts-sub-nav" :aria-label="t('web.texts.subNav')">
    <RouterLink :to="{ name: 'settingsTexts' }" exact-active-class="texts-sub-nav__current">
      {{ t('web.texts.navTexts') }}
    </RouterLink>
    <RouterLink :to="{ name: 'settingsTextsLanguages' }" exact-active-class="texts-sub-nav__current">
      {{ t('web.texts.navLanguages') }}
    </RouterLink>
  </nav>
</template>

<style scoped>
.texts-sub-nav {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-4);
  margin-bottom: var(--app-space-4);
  border-bottom: 1px solid var(--app-border);
}

.texts-sub-nav a {
  padding: var(--app-space-2) 0;
  color: var(--app-text-muted);
  text-decoration: none;
  border-bottom: 2px solid transparent;
}

.texts-sub-nav a.texts-sub-nav__current {
  color: var(--app-text);
  font-weight: 600;
  border-bottom-color: var(--app-selected);
}
</style>
