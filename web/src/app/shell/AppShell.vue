<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { routePermitted, visibleNavigation } from '@/app/navigation/access';
import { useSessionStore } from '@/app/stores/session';
import NoAccessView from '@/app/views/NoAccessView.vue';
import { leaveWaitsForSave } from '@/shared/form/unsavedChanges';
import { useText } from '@/shared/i18n';
import { AppLogo, UiButton, UiDrawer } from '@/shared/ui';
import AppHeader from './AppHeader.vue';
import AppNavigation from './AppNavigation.vue';
import AppSectionTabs from './AppSectionTabs.vue';
import BookingHost from './BookingHost.vue';
import ProductCreationHost from './ProductCreationHost.vue';

/**
 * W00.1: navigation on the left, header, content. Below 1,024 px the navigation moves into a drawer opened from the
 * header (Q-UX-1). A page the user may not open shows "no access" under its own URL (Q-SEC-7, H9), so that the
 * address can be reported and reloaded once the permission is granted.
 */
const DRAWER_ID = 'app-navigation-drawer';
/** The desktop layout (Q-UX-1): the navigation is always visible, so an open drawer closes (N3). */
const DESKTOP_LAYOUT = '(min-width: 1024px)';
const MAIN_ID = 'main-content';

const { t } = useText();
const route = useRoute();
const router = useRouter();
const session = useSessionStore();
const drawerOpen = ref(false);
const main = ref<HTMLElement | null>(null);

const holdsAny = (permissions: Parameters<typeof session.holdsAny>[0]) => session.holdsAny(permissions);
const navigation = computed(() => visibleNavigation((name) => router.hasRoute(name), holdsAny));
const permitted = computed(() => routePermitted(route, holdsAny));

/** H5: moves the focus to the content without changing the URL. */
function skipToContent(): void {
  main.value?.focus();
}

/**
 * W00.7: a new page whose predecessor held the focus (the button that switched the record went with it) leaves the
 * focus on the document body; it moves to the page's main heading, else to the content. A focus that survived the
 * change (a navigation link) stays where it is.
 */
function keepFocus(): void {
  const active = document.activeElement;
  if (active !== null && active !== document.body && active.isConnected) {
    return;
  }
  const heading = main.value?.querySelector<HTMLElement>('h1');
  if (heading === null || heading === undefined) {
    main.value?.focus();
    return;
  }
  heading.tabIndex = -1;
  heading.focus();
}
</script>

<template>
  <div class="app-shell" :class="{ 'app-shell--waiting': leaveWaitsForSave }">
    <a class="app-shell__skip" href="#main-content" @click.prevent="skipToContent">{{ t('web.shell.skipToContent') }}</a>
    <aside class="app-shell__sidebar app-on-dark">
      <div class="app-shell__brand">
        <AppLogo :size="32" />
        <span>{{ t('common.app.name') }}</span>
      </div>
      <AppNavigation :items="navigation" />
    </aside>
    <UiDrawer
      :id="DRAWER_ID"
      :open="drawerOpen"
      :label="t('web.shell.navigation')"
      :close-when="DESKTOP_LAYOUT"
      :fallback-focus-id="MAIN_ID"
      @close="drawerOpen = false"
    >
      <div class="app-on-dark">
        <div class="app-shell__brand app-shell__brand--drawer">
          <AppLogo :size="32" />
          <span>{{ t('common.app.name') }}</span>
          <UiButton
            class="app-shell__close"
            icon="close"
            variant="quiet"
            :aria-label="t('web.shell.closeNavigation')"
            @click="drawerOpen = false"
          />
        </div>
        <AppNavigation :items="navigation" @navigate="drawerOpen = false" />
      </div>
    </UiDrawer>
    <div class="app-shell__main">
      <AppHeader :navigation-id="DRAWER_ID" :navigation-open="drawerOpen" @open-navigation="drawerOpen = true" />
      <main :id="MAIN_ID" ref="main" class="app-shell__content" tabindex="-1"
        :aria-busy="leaveWaitsForSave ? 'true' : undefined">
        <!-- W23.1: the tab bar of a tabbed section (settings) above the pages of its tabs. -->
        <AppSectionTabs />
        <BookingHost />
        <ProductCreationHost />
        <NoAccessView v-if="!permitted" />
        <!-- W00.7: a page belongs to its path: /users/5 → /users/6 mounts the page anew (the query does not). -->
        <RouterView v-else v-slot="{ Component, route: shown }">
          <component :is="Component" :key="shown.path" @vue:mounted="keepFocus" />
        </RouterView>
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

/* M1-W0 (5): leaving waits for a running save (the notice area says so). */
.app-shell--waiting {
  cursor: progress;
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

.app-shell__brand--drawer {
  padding-right: var(--app-space-2);
}

.app-shell__brand--drawer span {
  flex: 1 1 auto;
}

.app-shell__close {
  color: var(--app-nav-text);
}

.app-shell__main {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.app-shell__content {
  padding: var(--app-space-5);
  /* W00: the end of the page can be scrolled clear of the notices at the bottom. */
  padding-bottom: calc(var(--app-space-5) + var(--app-notice-area-height, 0px));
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
    padding-bottom: calc(var(--app-space-4) + var(--app-notice-area-height, 0px));
  }
}

@media (max-width: 479px) {
  .app-shell__content {
    padding: var(--app-space-3);
    padding-bottom: calc(var(--app-space-3) + var(--app-notice-area-height, 0px));
  }
}
</style>
