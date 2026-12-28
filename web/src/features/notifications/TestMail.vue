<script setup lang="ts">
import { onScopeDispose, ref, shallowRef, useId, watch } from 'vue';
import { api, call, isApiError, requestTimeout } from '@/api';
import { TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { UiButton, UiMessage, type MessageTone } from '@/shared/ui';

/**
 * W23.2 "send test mail": to the signed-in user, with the settings as saved (D56). Unsaved changes are not tested, and the
 * page says so beside the button. The result says why it failed in the server's words for the cause (422), which never
 * repeat what the mail server said. It belongs to the settings it was made with: it goes when others are saved.
 */
const props = defineProps<{
  /** The mail settings on the page differ from the saved ones. */
  unsaved: boolean;
  /** Changes whenever the mail settings are saved. */
  savedState: string;
}>();
const { t, locale } = useText();
const stored = useStoredMessages();

/** The server gives up after 25 s; its answer still has to arrive. */
const TIMEOUT_MS = 40_000;
const UNPROCESSABLE = 422;
const noteId = useId();
const running = ref(false);
const result = shallowRef<{ tone: MessageTone; text: StoredText }>();
/** Leaving the page does not wait for the answer; nobody reads it then. */
const left = new AbortController();
onScopeDispose(() => left.abort());

watch(() => props.savedState, () => {
  result.value = undefined;
});

async function answer(): Promise<{ tone: MessageTone; text: StoredText }> {
  const language = locale.value; // of the server's reason
  try {
    const { address } = await call(api.sendTestMail({ headers: requestTimeout(TIMEOUT_MS), signal: left.signal }));
    return { tone: 'info', text: { key: textKey('web.notificationSettings.test.sent'), args: [address] } };
  } catch (error) {
    if (isApiError(error) && error.status === UNPROCESSABLE) {
      return { tone: 'error', text: { text: error.detail, language } };
    }
    throw error;
  }
}

async function send(): Promise<void> {
  const tested = props.savedState;
  running.value = true;
  result.value = undefined;
  try {
    const answered = await answer();
    result.value = tested === props.savedState ? answered
      : { tone: 'info', text: { key: textKey('web.notificationSettings.test.outdated') } };
  } finally {
    running.value = false;
  }
}
</script>

<template>
  <div class="test-mail">
    <p :id="noteId" class="test-mail__note">
      {{ unsaved ? t('web.notificationSettings.test.unsaved') : t('web.notificationSettings.test.note') }}
    </p>
    <UiButton variant="secondary" :label="t('web.notificationSettings.test.send')" :busy="running"
      :aria-describedby="noteId" @click="send" />
    <p v-if="running" class="test-mail__note" role="status">{{ t('web.notificationSettings.test.running') }}</p>
    <UiMessage v-if="result !== undefined" :tone="result.tone"
      :politeness="result.tone === 'error' ? 'assertive' : 'polite'">
      {{ stored.text(result.text, TRY_AGAIN) }}
    </UiMessage>
  </div>
</template>

<style scoped>
.test-mail {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-2);
}

.test-mail__note {
  margin: 0;
}
</style>
