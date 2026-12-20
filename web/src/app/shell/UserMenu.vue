<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import { ShellRoute } from '@/app/router/names';
import { useSessionStore } from '@/app/stores/session';
import { confirmLeave } from '@/shared/form/unsavedChanges';
import { COLOR_SCHEME_CHOICES, useColorScheme, type ColorSchemeChoice } from '@/shared/composables/useColorScheme';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { UiIcon, UiMenuButton, type IconName, type MenuAction, type MenuEntry } from '@/shared/ui';

/** Route of the own profile (W23.5); its entry appears when the feature registers the route. */
const PROFILE_ROUTE = 'profile';
const MENU_ID = 'user-menu';
const COLOR_SCHEMES: Record<ColorSchemeChoice, { key: TextKey; icon: IconName }> = {
  light: { key: textKey('web.colorScheme.light'), icon: 'lightScheme' },
  dark: { key: textKey('web.colorScheme.dark'), icon: 'darkScheme' },
  system: { key: textKey('web.colorScheme.system'), icon: 'systemScheme' },
};

const { t } = useText();
const router = useRouter();
const session = useSessionStore();
const colorScheme = useColorScheme();

const displayName = computed(() => session.user?.displayName ?? '');

const profileEntries = computed<MenuEntry[]>(() => (router.hasRoute(PROFILE_ROUTE)
  ? [{ kind: 'action', id: 'profile', label: t('web.shell.profile'), icon: 'user',
      select: () => void router.push({ name: PROFILE_ROUTE }) }]
  : []));

const colorSchemeActions = computed<MenuAction[]>(() => COLOR_SCHEME_CHOICES.map((choice) => ({
  kind: 'action',
  id: `colorScheme-${choice}`,
  label: t(COLOR_SCHEMES[choice].key),
  icon: COLOR_SCHEMES[choice].icon,
  checked: colorScheme.choice.value === choice,
  select: () => colorScheme.choose(choice),
})));

const entries = computed<MenuEntry[]>(() => [
  ...profileEntries.value,
  { kind: 'group', id: 'colorScheme', label: t('web.colorScheme.title'), actions: colorSchemeActions.value },
  { kind: 'separator', id: 'end' },
  { kind: 'action', id: 'signOut', label: t('web.shell.signOut'), icon: 'signOut', select: () => void signOut() },
]);

/** W00.7: unsaved changes are asked about before signing out; the sign-in page is then reached without a question. */
async function signOut(): Promise<void> {
  if (!(await confirmLeave())) {
    return;
  }
  try {
    await session.signOut();
  } finally {
    await router.push({ name: ShellRoute.LOGIN });
  }
}
</script>

<template>
  <UiMenuButton :id="MENU_ID" :label="t('web.shell.userMenu', [displayName])" :entries="entries">
    <UiIcon name="user" />
    <span class="user-menu__name">{{ displayName }}</span>
    <UiIcon name="expand" />
  </UiMenuButton>
</template>

<style scoped>
@media (max-width: 1023px) {
  .user-menu__name {
    display: none;
  }
}
</style>
