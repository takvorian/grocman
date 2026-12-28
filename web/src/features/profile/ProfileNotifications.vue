<script setup lang="ts">
import { computed, onMounted } from 'vue';
import { api, call } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useReading } from '@/shared/composables/useReading';
import { textKey, useText } from '@/shared/i18n';
import { OWN_SETTINGS, SettingEntriesForm, useSettingEntries } from '@/shared/settings';

/**
 * W23.5, FM-N-2: the events the signed-in user wants to be told about; the server stores the ones not wanted, so that an
 * event added later reaches everybody (D56 (e)). Whether the user is marked as a recipient of mails only
 * SETTINGS_ADMIN may read: everybody else is told that it takes an administrator.
 */
const UNSUBSCRIBED = 'user.unsubscribedNotifications';
const RECIPIENTS = 'notifications.mailRecipients';
const { t } = useText();
const session = useSessionStore();
const settings = useSettingEntries({
  source: OWN_SETTINGS,
  include: ({ key }) => key === UNSUBSCRIBED,
  texts: { [UNSUBSCRIBED]: {
    label: textKey('web.profile.notifications.label'), help: textKey('web.profile.notifications.help'),
  } },
  inverted: [UNSUBSCRIBED],
  // nothing in the running UI follows it; the colour scheme in the same answer may be older than a choice being saved
  applied: () => undefined,
});

/** The ids of the recipients, `undefined` for who may not read them. */
const recipients = useReading(async (signal) => {
  const setting = (await call(api.getSettings({ signal }))).find(({ key }) => key === RECIPIENTS);
  const ids = setting?.value ?? setting?.defaultValue;
  return typeof ids === 'string' ? ids.split(',') : undefined;
});
onMounted(() => settings.load());
onMounted(() => {
  if (session.holdsAny(['SETTINGS_ADMIN'])) {
    void recipients.load();
  }
});

const mailNote = computed(() => {
  if (session.user?.email === undefined) {
    return t('web.profile.notifications.withoutAddress');
  }
  const ids = recipients.value.value;
  if (ids === undefined) {
    return t('web.profile.notifications.recipientsUnknown');
  }
  return ids.includes(String(session.user.id)) ? t('web.profile.notifications.recipient')
    : t('web.profile.notifications.noRecipient');
});
</script>

<template>
  <section class="profile-notifications" aria-labelledby="profile-notifications">
    <h2 id="profile-notifications" class="profile-notifications__title">{{ t('web.profile.notifications.title') }}</h2>
    <p class="profile-notifications__text">{{ mailNote }}</p>
    <p v-if="settings.loading.value" role="status">{{ t('web.settings.loading') }}</p>
    <SettingEntriesForm v-else-if="settings.entries.value.length > 0" :settings="settings"
      :legend="t('web.profile.notifications.legend')" />
  </section>
</template>

<style scoped>
.profile-notifications {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.profile-notifications__title {
  margin: 0;
  font-size: 1.125rem;
}

.profile-notifications__text {
  margin: 0;
}
</style>
