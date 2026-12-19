<script setup lang="ts">
import { useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import AppBreadcrumb from './AppBreadcrumb.vue';
import LanguageSwitcher from './LanguageSwitcher.vue';
import UserMenu from './UserMenu.vue';

/**
 * W00.1: menu button (narrow screens), path, the places of the global search (W00.4) and the bell (W00.5), language
 * switcher and user menu. Search and bell come with later milestones; their places stay empty until then.
 */
defineProps<{ navigationId: string; navigationOpen: boolean }>();
const emit = defineEmits<{ openNavigation: [] }>();
const { t } = useText();
</script>

<template>
  <header class="app-header">
    <UiButton
      class="app-header__menu"
      icon="menu"
      variant="quiet"
      :aria-label="t('web.shell.openNavigation')"
      :aria-expanded="navigationOpen ? 'true' : 'false'"
      :aria-controls="navigationOpen ? navigationId : undefined"
      @click="emit('openNavigation')"
    />
    <AppBreadcrumb class="app-header__path" />
    <div class="app-header__search" data-reserved="W00.4"></div>
    <div class="app-header__bell" data-reserved="W00.5"></div>
    <LanguageSwitcher class="app-header__language" />
    <UserMenu />
  </header>
</template>

<style scoped>
.app-header {
  display: flex;
  align-items: center;
  gap: var(--app-space-3);
  min-height: var(--app-header-height);
  padding: 0 var(--app-space-5);
  background: var(--app-surface);
  border-bottom: 1px solid var(--app-border);
}

.app-header__path {
  flex: 1 1 auto;
  min-width: 0;
}

.app-header__language {
  flex: none;
}

.app-header__search:empty,
.app-header__bell:empty {
  display: none;
}

.app-header__menu {
  display: none;
  flex: none;
}

@media (max-width: 1023px) {
  .app-header {
    gap: var(--app-space-2);
    padding: 0 var(--app-space-2);
  }

  .app-header__menu {
    display: inline-flex;
  }
}
</style>
