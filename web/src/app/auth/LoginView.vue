<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { REDIRECT_QUERY, safeRedirect } from '@/app/router/names';
import LanguageSwitcher from '@/app/shell/LanguageSwitcher.vue';
import { useSessionStore } from '@/app/stores/session';
import BarePage from '@/app/views/BarePage.vue';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { AppLogo, UiButton, UiCheckbox, UiMessage, UiTextField, type FieldMessage } from '@/shared/ui';

/**
 * W01: sign-in. Only texts under web.login.* and common.app.* exist before sign-in. The server answers every wrong
 * input alike (W01.2) and locks after five failures with a waiting time (Q-SEC-4, D12), which counts down here.
 */
const APK_DOWNLOAD_PATH = '/download/grocman.apk';
const USERNAME_FIELD = 'username';
const PASSWORD_FIELD = 'password';
const MILLISECONDS_PER_SECOND = 1000;
/** L5: how often the remaining waiting time is recomputed; its text changes at most once a second. */
const COUNTDOWN_INTERVAL = MILLISECONDS_PER_SECOND;

const { t, locale } = useText();
const format = useFormat();
const route = useRoute();
const router = useRouter();
const session = useSessionStore();

const username = ref('');
const password = ref('');
const rememberMe = ref(false);
const busy = ref(false);
const failure = ref<ApiError | null>(null);
/** The language of the server's messages in `failure`: the page's when the request was sent (Q-I18N-3). */
const failureLanguage = ref('');
/** L5: end of the lock-out (epoch milliseconds) and the time last looked at. */
const lockedUntil = ref<number | null>(null);
const now = ref(Date.now());
let countdown: ReturnType<typeof setInterval> | undefined;

function stopCountdown(): void {
  clearInterval(countdown);
  countdown = undefined;
}

function tick(): void {
  now.value = Date.now();
  if (lockedUntil.value !== null && now.value >= lockedUntil.value) {
    lockedUntil.value = null;
    failure.value = null;
    stopCountdown();
  }
}

function startCountdown(seconds: number): void {
  lockedUntil.value = Date.now() + seconds * MILLISECONDS_PER_SECOND;
  now.value = Date.now();
  stopCountdown();
  countdown = setInterval(tick, COUNTDOWN_INTERVAL);
}

onBeforeUnmount(stopCountdown);

const message = computed(() => {
  const error = failure.value;
  if (error === null) {
    return '';
  }
  if (lockedUntil.value !== null) {
    return t('web.login.locked', [format.relativeDuration((lockedUntil.value - now.value) / MILLISECONDS_PER_SECOND)]);
  }
  if (error.detail === '') {
    return t('web.login.unavailable');
  }
  return failureLanguage.value === locale.value ? error.detail : t('web.login.failed');
});

/** The server's messages of a field; after a language switch the general message stands for them. */
function errorsOf(field: string): readonly FieldMessage[] {
  return failureLanguage.value === locale.value ? failure.value?.errorsOf(field) ?? [] : [];
}

function show(error: ApiError): void {
  failure.value = error;
  if (error.code === ErrorCode.LOGIN_LOCKED && error.retryAfterSeconds !== undefined) {
    startCountdown(error.retryAfterSeconds);
  }
}

async function submit(): Promise<void> {
  busy.value = true;
  failure.value = null;
  lockedUntil.value = null;
  stopCountdown();
  failureLanguage.value = locale.value;
  try {
    await session.signIn({ username: username.value, password: password.value, rememberMe: rememberMe.value });
    await router.replace(safeRedirect(route.query[REDIRECT_QUERY]));
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    show(error);
    password.value = '';
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <BarePage title-id="login-title">
    <header class="login__brand">
      <AppLogo :size="72" />
      <h1 id="login-title">{{ t('common.app.name') }}</h1>
      <p>{{ t('common.app.tagline') }}</p>
    </header>
    <form class="login__form" novalidate @submit.prevent="submit">
      <UiTextField
        id="login-username"
        v-model="username"
        :label="t('web.login.username')"
        :errors="errorsOf(USERNAME_FIELD)"
        autocomplete="username"
        autocapitalize="none"
        :spellcheck="false"
        required
      />
      <UiTextField
        id="login-password"
        v-model="password"
        :label="t('web.login.password')"
        :errors="errorsOf(PASSWORD_FIELD)"
        type="password"
        autocomplete="current-password"
        required
      />
      <div class="login__options">
        <UiCheckbox id="login-remember" v-model="rememberMe" :label="t('web.login.rememberMe')" />
        <LanguageSwitcher />
      </div>
      <UiMessage v-if="message" tone="error">{{ message }}</UiMessage>
      <UiButton type="submit" :label="t('web.login.submit')" :busy="busy" full-width />
    </form>
    <footer class="login__footer">
      <a :href="APK_DOWNLOAD_PATH">{{ t('web.login.downloadApp') }}</a>
    </footer>
  </BarePage>
</template>

<style scoped>
.login__brand {
  text-align: center;
}

.login__brand h1 {
  margin-top: var(--app-space-2);
}

.login__brand p {
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.login__form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.login__options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-3);
  flex-wrap: wrap;
}

.login__footer {
  text-align: center;
  font-size: 0.875rem;
}
</style>
