<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { REDIRECT_QUERY, safeRedirect, ShellRoute } from '@/app/router/names';
import LanguageSwitcher from '@/app/shell/LanguageSwitcher.vue';
import { useSessionStore } from '@/app/stores/session';
import BarePage from '@/app/views/BarePage.vue';
import { usePasswordRules } from '@/shared/account';
import { serverFieldMessage, TRY_AGAIN, useStoredMessages } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { AppLogo, UiButton, UiMessage, UiTextField, type FieldMessage } from '@/shared/ui';

/**
 * W01.3, Q-SEC-8: the forced password change at first sign-in. The router keeps the user here until the password is
 * changed; the only other way out is signing out. The password rules are the server's (D13): they are the hint of the
 * new password, its field errors are shown at the fields. W00.7: an empty field is said at the field (the first one
 * gets the focus) and nothing is sent.
 */
const CURRENT_FIELD = 'currentPassword';
const NEW_FIELD = 'newPassword';
const REPEAT_MISMATCH = 'REPEAT_MISMATCH';
const REQUIRED = 'REQUIRED';

const { t, locale } = useText();
const messages = useStoredMessages();
const route = useRoute();
const router = useRouter();
const session = useSessionStore();

const currentPassword = ref('');
const newPassword = ref('');
const repeatedPassword = ref('');
const busy = ref(false);
const failure = ref<ApiError | null>(null);
/** The language of the server's messages in `failure`: the page's when the request was sent (Q-I18N-3). */
const failureLanguage = ref('');
const repeatMismatch = ref(false);
const rules = usePasswordRules('own');

/** The fields in page order, with their element ids: an empty one is named at the field. */
const FIELDS = [
  { id: 'password-current', value: currentPassword },
  { id: 'password-new', value: newPassword },
  { id: 'password-repeat', value: repeatedPassword },
] as const;
type FieldId = (typeof FIELDS)[number]['id'];
const empty = ref<FieldId[]>([]);
FIELDS.forEach((field) => watch(field.value, () => {
  empty.value = empty.value.filter((id) => id !== field.id);
}));

function requiredErrors(id: FieldId): FieldMessage[] {
  return empty.value.includes(id) ? [{ code: REQUIRED, message: t('web.form.required') }] : [];
}

/** The server's messages of a field in the language of the page now. */
function serverErrors(field: string): FieldMessage[] {
  return messages.fieldMessages((failure.value?.errorsOf(field) ?? [])
    .map((error) => serverFieldMessage(error, failureLanguage.value)));
}

const currentErrors = computed(() => [...requiredErrors('password-current'),
  ...serverErrors(CURRENT_FIELD)]);
const newErrors = computed(() => [...requiredErrors('password-new'), ...serverErrors(NEW_FIELD)]);
const repeatErrors = computed<FieldMessage[]>(() => (repeatMismatch.value
  ? [{ code: REPEAT_MISMATCH, message: t('web.password.mismatch') }]
  : requiredErrors('password-repeat')));

/** Names the empty fields and focuses the first; `true` when every field is filled in. */
function allFilledIn(): boolean {
  empty.value = FIELDS.filter((field) => field.value.value === '').map((field) => field.id);
  const [first] = empty.value;
  if (first !== undefined) {
    document.getElementById(first)?.focus();
  }
  return first === undefined;
}
/** A problem that is not about one field (e.g. lost connection); field errors stand at their fields. */
const generalMessage = computed(() => {
  const error = failure.value;
  if (error === null || error.code === ErrorCode.VALIDATION_FAILED) {
    return '';
  }
  return error.detail === '' ? t('web.password.unavailable')
    : messages.text({ text: error.detail, language: failureLanguage.value }, TRY_AGAIN);
});

async function submit(): Promise<void> {
  failure.value = null;
  repeatMismatch.value = false;
  if (!allFilledIn()) {
    return;
  }
  repeatMismatch.value = newPassword.value !== repeatedPassword.value;
  if (repeatMismatch.value) {
    return;
  }
  busy.value = true;
  failureLanguage.value = locale.value;
  try {
    await session.changePassword(currentPassword.value, newPassword.value);
    await router.replace(safeRedirect(route.query[REDIRECT_QUERY]));
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    failure.value = error;
  } finally {
    busy.value = false;
  }
}

async function signOut(): Promise<void> {
  try {
    await session.signOut();
  } finally {
    await router.replace({ name: ShellRoute.LOGIN });
  }
}
</script>

<template>
  <BarePage title-id="password-title">
    <header class="password__brand">
      <AppLogo :size="48" />
      <h1 id="password-title">{{ t('web.password.title') }}</h1>
    </header>
    <div class="password__language">
      <LanguageSwitcher />
    </div>
    <p class="password__intro">{{ t('web.password.intro') }}</p>
    <form class="password__form" novalidate @submit.prevent="submit">
      <UiTextField
        id="password-current" v-model="currentPassword" :label="t('web.password.current')" :errors="currentErrors"
        type="password" autocomplete="current-password" required
      />
      <UiTextField
        id="password-new" v-model="newPassword" :label="t('web.password.new')" :errors="newErrors" :hint="rules"
        type="password" autocomplete="new-password" required
      />
      <UiTextField
        id="password-repeat" v-model="repeatedPassword" :label="t('web.password.repeat')" :errors="repeatErrors"
        type="password" autocomplete="new-password" required
      />
      <UiMessage v-if="generalMessage" tone="error">{{ generalMessage }}</UiMessage>
      <UiButton type="submit" :label="t('web.password.submit')" :busy="busy" full-width />
      <UiButton :label="t('web.password.signOut')" variant="quiet" full-width @click="signOut" />
    </form>
  </BarePage>
</template>

<style scoped>
.password__brand {
  display: flex;
  align-items: center;
  gap: var(--app-space-3);
}

.password__language {
  display: flex;
  justify-content: flex-end;
}

.password__intro {
  color: var(--app-text-muted);
}

.password__form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
