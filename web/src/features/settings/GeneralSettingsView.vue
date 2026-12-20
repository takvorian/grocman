<script setup lang="ts">
import { onMounted } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { useText } from '@/shared/i18n';
import { UiPageHeader } from '@/shared/ui';
import SettingEntriesForm from './SettingEntriesForm.vue';
import { SETTING_TEXTS } from './settingTexts';
import { useSettingEntries } from './useSettingEntries';

/**
 * W23.1 "Allgemein", FM-SET: the general settings of the installation (time zone, currency, week start, default
 * colour scheme). The default language is not a setting: it is chosen under "Languages & texts" (W25.3).
 */
const GROUP = 'general.';
const { t } = useText();
const session = useSessionStore();
const settings = useSettingEntries({
  include: (setting) => setting.key.startsWith(GROUP),
  texts: SETTING_TEXTS,
  // The contract does not say who may change a setting; the general ones need SETTINGS_ADMIN (backend default).
  canChange: () => session.holdsAny(['SETTINGS_ADMIN']),
});

onMounted(() => settings.load());
</script>

<template>
  <UiPageHeader :title="t('web.settings.general.title')" />
  <p v-if="settings.loading.value" role="status">{{ t('web.settings.loading') }}</p>
  <SettingEntriesForm v-else :settings="settings" :legend="t('web.settings.general.legend')" />
</template>
