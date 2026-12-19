<script setup lang="ts">
import { useI18n } from 'vue-i18n';
import { isGroup, type NavigationItem } from '@/app/navigation/navigation';
import { AppIcon } from '@/shared/ui';

/** W00.2: the navigation entries the user may see (computed by the shell). */
defineProps<{ items: readonly NavigationItem[] }>();
const emit = defineEmits<{ navigate: [] }>();
const { t } = useI18n();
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
          <AppIcon :name="item.icon" />
          <span>{{ t(item.key) }}</span>
        </RouterLink>
        <template v-else>
          <span class="app-nav__group">
            <AppIcon :name="item.icon" />
            <span>{{ t(item.key) }}</span>
          </span>
          <ul class="app-nav__list app-nav__list--nested">
            <li v-for="child in item.children" :key="child.key">
              <RouterLink
                class="app-nav__link app-nav__link--nested"
                exact-active-class="app-nav__link--active"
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
  padding-left: calc(var(--app-space-4) + 1rem + var(--app-space-3));
  font-size: 0.875rem;
}

.app-nav__link:hover {
  background: var(--app-nav-hover);
}

.app-nav__link:focus-visible {
  outline-color: var(--app-nav-marker);
  outline-offset: -2px;
}

.app-nav__link--active {
  background: var(--app-nav-active);
  border-left-color: var(--app-nav-marker);
  font-weight: 600;
}
</style>
