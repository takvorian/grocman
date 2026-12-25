<script setup lang="ts">
import { useRoute } from 'vue-router';
import { partShown } from '@/app/navigation/access';
import { isGroup, type NavigationItem, type NavigationPage } from '@/app/navigation/navigation';
import { useText } from '@/shared/i18n';
import { UiIcon } from '@/shared/ui';

/** W00.2: the navigation entries the user may see (computed by the shell). */
defineProps<{ items: readonly NavigationItem[] }>();
const emit = defineEmits<{ navigate: [] }>();
const { t } = useText();
const route = useRoute();
const ACTIVE = 'app-nav__link--active';

/** The router marks the entry of the page; while the address names a part of it, the entry of the part is marked. */
function marks(page: NavigationPage): Record<string, unknown> {
  const part = partShown(route);
  if (part === undefined) {
    return { exactActiveClass: ACTIVE, class: { [ACTIVE]: route.meta.under === page.route } };
  }
  const shown = part.route === page.route;
  return { exactActiveClass: '', class: { [ACTIVE]: shown }, 'aria-current': shown ? 'page' : undefined };
}
</script>

<template>
  <nav class="app-nav" :aria-label="t('web.shell.navigation')">
    <ul class="app-nav__list">
      <li v-for="item in items" :key="item.key">
        <RouterLink
          v-if="!isGroup(item)"
          class="app-nav__link"
          exact-active-class="app-nav__link--active"
          :to="{ name: item.route }"
          @click="emit('navigate')"
        >
          <UiIcon :name="item.icon" />
          <span>{{ t(item.key) }}</span>
        </RouterLink>
        <template v-else>
          <span class="app-nav__group">
            <UiIcon :name="item.icon" />
            <span>{{ t(item.key) }}</span>
          </span>
          <ul class="app-nav__list app-nav__list--nested">
            <li v-for="child in item.children" :key="child.key">
              <RouterLink
                v-bind="marks(child)"
                class="app-nav__link app-nav__link--nested"
                :to="{ name: child.route }"
                @click="emit('navigate')"
              >
                <span>{{ t(child.key) }}</span>
              </RouterLink>
            </li>
          </ul>
        </template>
      </li>
    </ul>
  </nav>
</template>

<style scoped>
.app-nav__list {
  list-style: none;
  margin: 0;
  padding: 0;
}

.app-nav__list--nested {
  margin-bottom: var(--app-space-2);
}

.app-nav__link,
.app-nav__group {
  display: flex;
  align-items: center;
  gap: var(--app-space-3);
  padding: var(--app-space-2) var(--app-space-4);
  color: var(--app-nav-text);
  text-decoration: none;
  border-left: 3px solid transparent;
}

.app-nav__group {
  margin-top: var(--app-space-3);
  color: var(--app-nav-text-muted);
  font-size: 0.8125rem;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.app-nav__link--nested {
  padding-left: calc(var(--app-space-4) + 1.125rem + var(--app-space-3));
  font-size: 0.875rem;
}

.app-nav__link:hover {
  background: var(--app-nav-hover);
}

.app-nav__link:focus-visible {
  outline-offset: -2px;
}

.app-nav__link--active {
  background: var(--app-nav-active);
  border-left-color: var(--app-nav-marker);
  font-weight: 600;
}
</style>
