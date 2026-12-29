<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue';
import { api, call, type DailyMailPreviewResponse } from '@/api';
import { useReading } from '@/shared/composables/useReading';
import { enumKey, useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiButton, UiMessage } from '@/shared/ui';

/**
 * W23.2, W23.5: what the next daily mail to the signed-in user would say, with the settings as saved, and whether it would be
 * sent. It says no more than the server knows: neither the time of day nor "at most one a day" is considered. The mail is
 * plain text in its own language. A preview belongs to the settings and the language it was asked with: when others are saved,
 * what is shown goes, and one still being read is read again.
 */
const props = defineProps<{
  /** Settings on the page differ from the saved ones. */
  unsaved: boolean;
  /** Changes whenever settings or the language of the user are saved. */
  savedState: string;
}>();
type Obstacle = NonNullable<DailyMailPreviewResponse['obstacle']>;

const { t } = useText();
const noteId = useId();
const unsavedId = useId();
const buttonId = useId();
/** Counts the changes of the saved state, so that a language chosen again does not bring an old preview back. */
const revision = ref(0);
const preview = useReading(async (signal) => {
  const askedAt = revision.value;
  return { askedAt, answer: await call(api.previewDailyMail({ signal })) };
});
watch(() => props.savedState, () => {
  revision.value += 1;
  if (preview.loading.value) {
    void preview.load();
  }
});
const current = computed(() => {
  const read = preview.value.value;
  return read?.askedAt === revision.value ? read.answer : undefined;
});

/** The labels of the enum speak of one event; the preview is about all of them. */
function reasonOf(obstacle: Obstacle): string {
  if (obstacle === 'EVENT_NOT_MAILED') {
    return t('web.notificationSettings.preview.nothingMailed');
  }
  return obstacle === 'UNSUBSCRIBED' ? t('web.notificationSettings.preview.allUnsubscribed')
    : t(enumKey('MailObstacle', obstacle));
}

function verdictOf({ wouldBeSent, obstacle, mail }: DailyMailPreviewResponse): string {
  if (wouldBeSent) {
    return t('web.notificationSettings.preview.wouldBeSent');
  }
  if (obstacle === undefined) {
    return t('web.notificationSettings.preview.nothingNew');
  }
  return mail === undefined ? t('web.notificationSettings.preview.blocked', [reasonOf(obstacle)])
    : t('web.notificationSettings.preview.notSendable', [reasonOf(obstacle)]);
}

const message = computed(() => {
  if (current.value !== undefined) {
    return verdictOf(current.value);
  }
  return preview.value.value === undefined ? undefined : t('web.notificationSettings.preview.outdated');
});
const mail = computed(() => current.value?.mail);
/** What the preview leaves out matters for a mail and for "nothing new", not where a mail is ruled out. */
const hasLimits = computed(() => current.value !== undefined && (mail.value !== undefined || current.value.obstacle === undefined));
const linesOf = (paragraph: readonly string[]): string => paragraph.join('\n');
</script>

<template>
  <div class="daily-mail-preview">
    <p :id="noteId" class="daily-mail-preview__note">{{ t('web.notificationSettings.preview.note') }}</p>
    <p v-if="unsaved" :id="unsavedId" class="daily-mail-preview__note">
      {{ t('web.notificationSettings.preview.unsaved') }}
    </p>
    <UiButton :id="buttonId" variant="secondary" :label="t('web.notificationSettings.preview.show')"
      :busy="preview.loading.value" :aria-describedby="unsaved ? `${noteId} ${unsavedId}` : noteId"
      @click="preview.load()" />
    <ReferenceFailure :list="preview" :text="t('web.notificationSettings.preview.failed')" :next-field="buttonId" />
    <UiMessage v-if="message !== undefined" tone="info" politeness="polite">{{ message }}</UiMessage>
    <p v-if="hasLimits" class="daily-mail-preview__note">{{ t('web.notificationSettings.preview.limits') }}</p>
    <section v-if="mail !== undefined" class="daily-mail-preview__mail"
      :aria-label="t('web.notificationSettings.preview.mail')">
      <p class="daily-mail-preview__subject">
        {{ t('web.notificationSettings.preview.subject') }} <span :lang="mail.language">{{ mail.subject }}</span>
      </p>
      <p v-for="(paragraph, index) in mail.paragraphs" :key="index" :lang="mail.language"
        class="daily-mail-preview__paragraph">{{ linesOf(paragraph) }}</p>
    </section>
  </div>
</template>

<style scoped>
.daily-mail-preview {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-2);
}

.daily-mail-preview__note,
.daily-mail-preview__subject,
.daily-mail-preview__paragraph {
  margin: 0;
}

.daily-mail-preview__mail {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  box-sizing: border-box;
  width: 100%;
  padding: var(--app-space-4);
  overflow-wrap: anywhere;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.daily-mail-preview__subject {
  font-weight: 600;
}

/* A paragraph is a list of lines. */
.daily-mail-preview__paragraph {
  white-space: pre-line;
}
</style>
