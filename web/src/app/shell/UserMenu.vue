<script setup lang="ts">
import { computed, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRouter } from 'vue-router';
import { ShellRoute } from '@/app/router/names';
import { useSessionStore } from '@/app/stores/session';
import { COLOR_SCHEME_CHOICES, useColorScheme, type ColorSchemeChoice } from '@/shared/composables/useColorScheme';
import { AppIcon, Button, Menu, type MenuItem } from '@/shared/ui';

/** Route of the own profile (W23.5); its entry appears when the feature registers the route. */
const PROFILE_ROUTE = 'profile';
const MENU_ID = 'user-menu';
const COLOR_SCHEME_KEYS: Record<ColorSchemeChoice, string> = {
  light: 'web.colorScheme.light',
  dark: 'web.colorScheme.dark',
  system: 'web.colorScheme.system',
};
const COLOR_SCHEME_ICONS: Record<ColorSchemeChoice, string> = { light: 'sun', dark: 'moon', system: 'desktop' };

const { t } = useI18n();
const router = useRouter();
const session = useSessionStore();
const colorScheme = useColorScheme();
const menu = ref<InstanceType<typeof Menu> | null>(null);

const displayName = computed(() => session.user?.displayName ?? '');

const profileItems = computed<MenuItem[]>(() => (router.hasRoute(PROFILE_ROUTE)
  ? [{ label: t('web.shell.profile'), icon: 'oi oi-user', command: () => void router.push({ name: PROFILE_ROUTE }) }]
  : []));

const items = computed<MenuItem[]>(() => [
  ...profileItems.value,
  {
    label: t('web.colorScheme.title'),
    items: COLOR_SCHEME_CHOICES.map((choice) => ({
      label: t(COLOR_SCHEME_KEYS[choice]),
      icon: `oi oi-${COLOR_SCHEME_ICONS[choice]}`,
      current: colorScheme.choice.value === choice,
      command: () => colorScheme.choose(choice),
    })),
  },
  { separator: true },
  { label: t('web.shell.signOut'), icon: 'oi oi-sign-out', command: () => void signOut() },
]);

async function signOut(): Promise<void> {
  try {
    await session.signOut();
  } finally {
    await router.push({ name: ShellRoute.LOGIN });
  }
}

function toggle(event: Event): void {
  menu.value?.toggle(event);
}
</script>

<template>
  <div class="user-menu">
    <Button
      class="user-menu__button"
      text
      :aria-label="t('web.shell.userMenu', [displayName])"
      aria-haspopup="true"
      :aria-controls="MENU_ID"
      @click="toggle"
    >
      <AppIcon name="user" />
      <span class="user-menu__name">{{ displayName }}</span>
      <AppIcon name="angle-down" />
    </Button>
    <Menu :id="MENU_ID" ref="menu" :model="items" popup>
      <template #item="{ item, props }">
        <a v-bind="props.action" :aria-current="item.current ? 'true' : undefined">
          <span :class="[item.icon, 'user-menu__icon']" aria-hidden="true"></span>
          <span>{{ item.label }}</span>
          <AppIcon v-if="item.current" name="check" />
        </a>
      </template>
    </Menu>
  </div>
</template>

<style scoped>
.user-menu__button {
  display: inline-flex;
  gap: var(--app-space-2);
  color: var(--app-text);
}

@media (max-width: 1023px) {
  .user-menu__name {
    display: none;
  }
}
</style>
