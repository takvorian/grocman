<script setup lang="ts">
import { computed, onMounted } from 'vue';
import { usePreferencesStore } from '@/app/stores/preferences';
import { installationTimeZone } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { settingFieldId, SettingEntriesForm, useSettingEntries, type SettingGroup } from '@/shared/settings';
import { UiPageHeader } from '@/shared/ui';
import {
  MAIL_SETTINGS, NOTIFICATION_GROUPS, RECIPIENTS_SETTING, SECRET_DESTINATIONS,
} from './notificationGroups';
import { useRecipientChoices } from './recipients';
import { SETTING_TEXTS } from './settingTexts';
import TestMail from './TestMail.vue';

/**
 * W23.2, FM-N-2: how users are told about events: the mail server with a test mail, the sender, the channels of each event,
 * when mails are sent and who gets them. How many days ahead an event is reported belongs to the stock (FM-SET).
 */
const GROUP = 'notifications.';
const { t } = useText();
const preferences = usePreferencesStore();
const { users, mayReadUsers, options: recipientOptions } = useRecipientChoices();
const settings = useSettingEntries({
  include: ({ key }) => key.startsWith(GROUP),
  texts: SETTING_TEXTS,
  choices: { [RECIPIENTS_SETTING]: recipientOptions },
  secretDestinations: SECRET_DESTINATIONS,
  applied: (answer) => preferences.applySettings(answer),
});
onMounted(() => settings.load());

/** Without the users the page still works: recipients are then named by their numbers. */
const isReady = computed(() => !settings.loading.value && (users.records.value !== undefined || users.failed.value));

const groups = computed<SettingGroup[]>(() => [
  { id: 'server', legend: t('web.notificationSettings.server'), keys: NOTIFICATION_GROUPS.server },
  { id: 'sender', legend: t('web.notificationSettings.sender'), keys: NOTIFICATION_GROUPS.sender },
  { id: 'events', legend: t('web.notificationSettings.events'), keys: NOTIFICATION_GROUPS.events,
    table: t('web.notificationSettings.event') },
  { id: 'delivery', legend: t('web.notificationSettings.delivery'), keys: NOTIFICATION_GROUPS.delivery },
  { id: 'recipients', legend: t('web.notificationSettings.recipients'), keys: NOTIFICATION_GROUPS.recipients },
]);

const mailEntries = computed(() => settings.entries.value.filter(({ setting }) => MAIL_SETTINGS.includes(setting.key)));
const isMailUnsaved = computed(() => mailEntries.value.some(settings.changed));
const savedMailState = computed(() => mailEntries.value
  .map(({ setting }) => `${setting.key}:${setting.version ?? ''}`).join());
</script>

<template>
  <UiPageHeader :title="t('web.settings.tab.notifications')" />
  <SettingEntriesForm v-if="isReady" :settings="settings" :legend="t('web.settings.tab.notifications')"
    :groups="groups">
    <template #after-sender>
      <TestMail :unsaved="isMailUnsaved" :saved-state="savedMailState" />
    </template>
    <template #after-events>
      <RouterLink :to="{ name: 'settingsStock' }">{{ t('web.notificationSettings.leadDays') }}</RouterLink>
    </template>
    <template #after-delivery>
      <p class="notification-settings__note">
        {{ t('web.notificationSettings.timeZone', [installationTimeZone]) }}
      </p>
    </template>
    <template #after-recipients>
      <ReferenceFailure :list="users" :text="t('web.notificationSettings.usersFailed')"
        :next-field="settingFieldId(RECIPIENTS_SETTING)" />
      <p v-if="!mayReadUsers" class="notification-settings__note">
        {{ t('web.notificationSettings.usersNotReadable', [t(enumKey('Permission', 'USER_ADMIN'))]) }}
      </p>
    </template>
  </SettingEntriesForm>
  <p v-else role="status">{{ t('web.settings.loading') }}</p>
</template>

<style scoped>
.notification-settings__note {
  margin: 0;
}
</style>
