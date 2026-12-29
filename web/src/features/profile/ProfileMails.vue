<script setup lang="ts">
import { computed, onMounted, watch } from 'vue';
import { api, call, type MailReachResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useReading } from '@/shared/composables/useReading';
import { enumKey, useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiLiveRegion, useAnnouncer } from '@/shared/ui';

/**
 * W23.5, FM-N-2: for each event whether a mail about it would be sent to the signed-in user, and if not, why; read by the
 * server's rule, with the settings as saved. Of several reasons the server names the first, and nobody knows here whether a
 * mail arrives: the page says both. Read again when the own settings (`savedState`) or the own address were saved; until the
 * answer is there the page says that what it shows is that of before, and a changed answer is announced.
 */
const props = defineProps<{ savedState: number }>();
type Obstacle = NonNullable<MailReachResponse['obstacle']>;

const HEADING_ID = 'profile-mails';
const { t } = useText();
const session = useSessionStore();
const reach = useReading((signal) => call(api.listMyNotificationMails({ signal })));
onMounted(() => reach.load());
const announcer = useAnnouncer();
const isReadAgain = computed(() => reach.loading.value && reach.value.value !== undefined);

async function readAgain(): Promise<void> {
  const before = JSON.stringify(reach.value.value);
  await reach.load();
  const isAnswered = !reach.loading.value && !reach.failed.value;
  if (isAnswered && JSON.stringify(reach.value.value) !== before) {
    announcer.announce(t('web.profile.mails.changed'));
  }
}
watch([() => props.savedState, () => session.user?.email], readAgain);

const isInTheWay = (...obstacles: Obstacle[]): boolean =>
  reach.value.value?.some(({ obstacle }) => obstacle !== undefined && obstacles.includes(obstacle)) === true;
const needsAddress = computed(() => isInTheWay('ADDRESS_MISSING', 'ADDRESS_INVALID'));
const needsAdministrator = computed(() => isInTheWay('NOT_A_RECIPIENT'));
</script>

<template>
  <section class="profile-mails" :aria-labelledby="HEADING_ID">
    <h3 :id="HEADING_ID" class="profile-mails__title" tabindex="-1">{{ t('web.profile.mails.title') }}</h3>
    <ReferenceFailure :list="reach" :text="t('web.profile.mails.failed')" :next-field="HEADING_ID" />
    <p v-if="reach.value.value === undefined && !reach.failed.value" class="profile-mails__text">
      {{ t('web.profile.mails.loading') }}
    </p>
    <template v-if="reach.value.value !== undefined">
      <p v-if="isReadAgain" class="profile-mails__text">{{ t('web.profile.mails.checkingAgain') }}</p>
      <p class="profile-mails__text">{{ t('web.profile.mails.note') }}</p>
      <dl class="profile-mails__events" :aria-busy="isReadAgain">
        <div v-for="{ type, obstacle } in reach.value.value" :key="type" class="profile-mails__event">
          <dt>{{ t(enumKey('NotificationType', type)) }}</dt>
          <dd>{{ obstacle === undefined ? t('web.profile.mails.sent') : t(enumKey('MailObstacle', obstacle)) }}</dd>
        </div>
      </dl>
      <p v-if="needsAddress" class="profile-mails__text">{{ t('web.profile.mails.enterAddress') }}</p>
      <p v-if="needsAdministrator" class="profile-mails__text">{{ t('web.profile.mails.askAdministrator') }}</p>
    </template>
    <UiLiveRegion :announcer="announcer" />
  </section>
</template>

<style scoped>
.profile-mails {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.profile-mails__title {
  margin: 0;
  font-size: 1rem;
}

.profile-mails__text,
.profile-mails__events,
.profile-mails__event dd {
  margin: 0;
}

.profile-mails__events {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.profile-mails__event {
  display: flex;
  flex-wrap: wrap;
  gap: 0 var(--app-space-3);
}

.profile-mails__event dt {
  min-width: 14rem;
  font-weight: 600;
}
</style>
