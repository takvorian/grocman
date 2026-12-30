<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { textKey, useText } from '@/shared/i18n';
import { OWN_SETTINGS, SettingEntriesForm, useSettingEntries } from '@/shared/settings';
import ProfileMails from './ProfileMails.vue';

/**
 * W23.5, FM-N-2: the events the signed-in user wants to be told about; the server stores the ones not wanted, so that an
 * event added later reaches everybody (D56 (e)). Below them, which of them are mailed to the user at present.
 */
const UNSUBSCRIBED = 'user.unsubscribedNotifications';
const { t } = useText();
/** Counts the answers about the own settings: which mails are sent depends on them. */
const savedState = ref(0);
const settings = useSettingEntries({
  source: OWN_SETTINGS,
  include: ({ key }) => key === UNSUBSCRIBED,
  texts: { [UNSUBSCRIBED]: {
    label: textKey('web.profile.notifications.label'), help: textKey('web.profile.notifications.help'),
  } },
  inverted: [UNSUBSCRIBED],
  // nothing in the running UI follows it; the colour scheme in the same answer may be older than a choice being saved
  applied: () => {
    savedState.value += 1;
  },
});

onMounted(() => settings.load());
</script>

<template>
  <section class="profile-notifications" aria-labelledby="profile-notifications">
    <h2 id="profile-notifications" class="profile-notifications__title">{{ t('web.profile.notifications.title') }}</h2>
    <SettingEntriesForm :settings="settings" :legend="t('web.profile.notifications.legend')" />
    <ProfileMails :saved-state="savedState" />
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
</style>
