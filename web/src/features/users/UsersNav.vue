<script setup lang="ts">
import { computed } from 'vue';
import { useRoute } from 'vue-router';
import { useText } from '@/shared/i18n';
import { UsersRoute } from './routeNames';

/** W24: the sub-navigation between users and roles inside the tab "Users & roles"; the current part is marked. */
const { t } = useText();
const route = useRoute();
const onRoles = computed(() => String(route.name ?? '').startsWith(UsersRoute.ROLES));
</script>

<template>
  <nav class="users-nav" :aria-label="t('web.users.navigation')">
    <RouterLink :to="{ name: UsersRoute.USERS }" class="users-nav__link"
      :aria-current="onRoles ? undefined : 'page'">{{ t('web.users.title') }}</RouterLink>
    <RouterLink :to="{ name: UsersRoute.ROLES }" class="users-nav__link"
      :aria-current="onRoles ? 'page' : undefined">{{ t('web.roles.title') }}</RouterLink>
  </nav>
</template>

<style scoped>
.users-nav {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
  margin-bottom: var(--app-space-4);
}

.users-nav__link {
  padding: var(--app-space-1) var(--app-space-3);
  color: var(--app-link);
  text-decoration: none;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.users-nav__link[aria-current='page'] {
  color: var(--app-selected-text);
  background: var(--app-selected);
  border-color: var(--app-selected);
}

.users-nav__link:focus-visible {
  outline: 2px solid var(--app-focus);
  outline-offset: 2px;
}
</style>
