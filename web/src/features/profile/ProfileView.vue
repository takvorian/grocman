<script setup lang="ts">
import { api, call } from '@/api';
import LanguageSwitcher from '@/app/shell/LanguageSwitcher.vue';
import { AccessTokens, type TokenSource } from '@/shared/account';
import { COLOR_SCHEME_CHOICES, useColorScheme, type ColorSchemeChoice } from '@/shared/composables/useColorScheme';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import { UiPageHeader, UiSegmented, type ChoiceOption } from '@/shared/ui';
import { computed } from 'vue';
import AppPairing from './AppPairing.vue';
import PasswordForm from './PasswordForm.vue';
import ProfileForm from './ProfileForm.vue';
import ProfileNotifications from './ProfileNotifications.vue';

/**
 * W23.5: the personal settings of the signed-in user – name and e-mail, language (at once, like the switcher in the
 * header, W00.3), colour scheme (Q-UX-6, the one `useColorScheme`), password, own access tokens (Q-SEC-3), the QR
 * code with which the app signs in (A01.1) and the notifications wanted ("Hinweise", FM-N-2).
 */
const { t } = useText();
const colorScheme = useColorScheme();

const SCHEME_KEYS: Record<ColorSchemeChoice, TextKey> = {
  light: textKey('web.colorScheme.light'),
  dark: textKey('web.colorScheme.dark'),
  system: textKey('web.colorScheme.system'),
};
const schemes = computed<ChoiceOption[]>(() => COLOR_SCHEME_CHOICES.map((choice) => ({
  value: choice, label: t(SCHEME_KEYS[choice]),
})));

function chooseScheme(value: string): void {
  const choice = COLOR_SCHEME_CHOICES.find((entry) => entry === value);
  if (choice !== undefined) {
    colorScheme.choose(choice);
  }
}

/** The remembered view of the token list (W00.6). */
const TOKENS_VIEW = 'profile.tokens';

const tokens: TokenSource = {
  list: (query, signal, headers) => call(api.listOwnTokens({ query, signal, headers })),
  create: (body) => call(api.createOwnToken({ body })),
  revoke: async (id) => {
    await call(api.revokeOwnToken({ path: { id } }));
  },
};
</script>

<template>
  <UiPageHeader :title="t('web.profile.title')" />
  <div class="profile">
    <ProfileForm />
    <section class="profile__section" aria-labelledby="profile-display">
      <h2 id="profile-display" class="profile__title">{{ t('web.profile.display') }}</h2>
      <div class="profile__choice">
        <span class="profile__label">{{ t('web.login.language') }}</span>
        <LanguageSwitcher />
      </div>
      <div class="profile__choice">
        <span class="profile__label">{{ t('web.colorScheme.title') }}</span>
        <UiSegmented :model-value="colorScheme.choice.value" :options="schemes" :label="t('web.colorScheme.title')"
          @update:model-value="chooseScheme" />
      </div>
    </section>
    <ProfileNotifications />
    <PasswordForm />
    <AccessTokens :source="tokens" :view-key="TOKENS_VIEW" />
    <AppPairing />
  </div>
</template>

<style scoped>
.profile {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-6);
  max-width: 60rem;
}

.profile__section {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.profile__title {
  margin: 0;
  font-size: 1.125rem;
}

.profile__choice {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
}

.profile__label {
  min-width: 10rem;
  color: var(--app-text-muted);
}
</style>
