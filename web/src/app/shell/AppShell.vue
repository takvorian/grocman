<script setup lang="ts">
import { computed, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRouter } from 'vue-router';
import { visibleNavigation } from '@/app/navigation/access';
import { useSessionStore } from '@/app/stores/session';
import { AppIcon, AppLogo, Button, Drawer } from '@/shared/ui';
import AppHeader from './AppHeader.vue';
import AppNavigation from './AppNavigation.vue';

/**
 * W00.1: navigation on the left, header, content. Below 1,024 px the navigation moves into a drawer opened from the
 * header (Q-UX-1: usable from 768 px).
 */
const { t } = useI18n();
const router = useRouter();
const session = useSessionStore();
const drawerOpen = ref(false);

const navigation = computed(() => visibleNavigation((name) => router.hasRoute(name),
  (permissions) => session.holdsAny(permissions)));
</script>

<template>
  <div class="app-shell">
    <a class="app-shell__skip" href="#main-content">{{ t('web.shell.skipToContent') }}</a>
    <aside class="app-shell__sidebar">
      <div class="app-shell__brand">
        <AppLogo :size="32" />
        <span>{{ t('common.app.name') }}</span>
      </div>
      <AppNavigation :items="navigation" />
    </aside>
    <Drawer
v-model:visible="drawerOpen" class="app-shell__drawer" :show-close-icon="false"
      :header="t('web.shell.navigation')">
      <template #header>
        <div class="app-shell__brand">
          <AppLogo :size="32" />
          <span>{{ t('common.app.name') }}</span>
        </div>
        <Button text class="app-shell__close" :aria-label="t('web.shell.closeNavigation')" @click="drawerOpen = false">
          <AppIcon name="times" />
        </Button>
      </template>
      <AppNavigation :items="navigation" @navigate="drawerOpen = false" />
    </Drawer>
    <div class="app-shell__main">
      <AppHeader :navigation-open="drawerOpen" @open-navigation="drawerOpen = true" />
      <main id="main-content" class="app-shell__content" tabindex="-1">
        <RouterView />
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  display: grid;
  grid-template-columns: var(--app-nav-width) minmax(0, 1fr);
  min-height: 100vh;
}

.app-shell__skip {
  position: absolute;
  left: var(--app-space-2);
  top: -3rem;
  z-index: 10;
  padding: var(--app-space-2) var(--app-space-3);
  background: var(--app-surface);
  border-radius: var(--app-radius);
}

.app-shell__skip:focus {
  top: var(--app-space-2);
}

.app-shell__sidebar {
  background: var(--app-nav-background);
  color: var(--app-nav-text);
  overflow-y: auto;
  position: sticky;
  top: 0;
  height: 100vh;
}

.app-shell__brand {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
  padding: var(--app-space-4);
  font-size: 1.125rem;
  font-weight: 700;
}

.app-shell__main {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.app-shell__content {
  padding: var(--app-space-5);
  outline: none;
}

@media (max-width: 1023px) {
  .app-shell {
    grid-template-columns: minmax(0, 1fr);
  }

  .app-shell__sidebar {
    display: none;
  }

  .app-shell__content {
    padding: var(--app-space-4);
  }
}
</style>

<style>
.app-shell__drawer.p-drawer {
  background: var(--app-nav-background);
  color: var(--app-nav-text);
  width: var(--app-nav-width);
}

.app-shell__drawer .p-drawer-header {
  justify-content: space-between;
  padding: 0 var(--app-space-2) 0 0;
}

.app-shell__drawer .p-drawer-content {
  padding: 0;
}

.app-shell__close.p-button {
  color: var(--app-nav-text);
}
</style>
