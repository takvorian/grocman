<script setup lang="ts">
import { computed, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRoute, useRouter } from 'vue-router';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { safeRedirect } from '@/app/router/guard';
import { REDIRECT_QUERY } from '@/app/router/names';
import LanguageSwitcher from '@/app/shell/LanguageSwitcher.vue';
import { useSessionStore } from '@/app/stores/session';
import { useFormat } from '@/shared/format';
import { AppLogo, Button, Checkbox, FieldErrors, InputText, Message } from '@/shared/ui';

/**
 * W01: sign-in. Only texts under web.login.* and common.app.* exist before sign-in. The server answers every wrong
 * input alike (W01.2) and locks after five failures with a waiting time (Q-SEC-4, D12).
 */
const APK_DOWNLOAD_PATH = '/download/grocman.apk';

const { t } = useI18n();
const format = useFormat();
const route = useRoute();
const router = useRouter();
const session = useSessionStore();

const username = ref('');
const password = ref('');
const rememberMe = ref(false);
const busy = ref(false);
const failure = ref<ApiError | null>(null);

const message = computed(() => {
  const error = failure.value;
  if (error === null) {
    return '';
  }
  if (error.code === ErrorCode.LOGIN_LOCKED && error.retryAfterSeconds !== undefined) {
    return t('web.login.locked', [format.relativeDuration(error.retryAfterSeconds)]);
  }
  return error.detail === '' ? t('web.login.unavailable') : error.detail;
});

async function submit(): Promise<void> {
  busy.value = true;
  failure.value = null;
  try {
    await session.signIn({ username: username.value, password: password.value, rememberMe: rememberMe.value });
    await router.replace(safeRedirect(route.query[REDIRECT_QUERY]));
  } catch (error) {
    if (!isApiError(error)) {
      throw error;
    }
    failure.value = error;
    password.value = '';
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <main class="login">
    <section class="login__card" aria-labelledby="login-title">
      <header class="login__brand">
        <AppLogo :size="72" />
        <h1 id="login-title">{{ t('common.app.name') }}</h1>
        <p>{{ t('common.app.tagline') }}</p>
      </header>
      <form class="login__form" novalidate @submit.prevent="submit">
        <div class="login__field">
          <label for="login-username">{{ t('web.login.username') }}</label>
          <InputText
            id="login-username"
            v-model="username"
            autocomplete="username"
            autocapitalize="none"
            spellcheck="false"
            required
            fluid
            :invalid="(failure?.errorsOf('username').length ?? 0) > 0"
            aria-describedby="login-username-errors"
          />
          <FieldErrors id="login-username-errors" :errors="failure?.errorsOf('username') ?? []" />
        </div>
        <div class="login__field">
          <label for="login-password">{{ t('web.login.password') }}</label>
          <InputText
            id="login-password"
            v-model="password"
            type="password"
            autocomplete="current-password"
            required
            fluid
            :invalid="(failure?.errorsOf('password').length ?? 0) > 0"
            aria-describedby="login-password-errors"
          />
          <FieldErrors id="login-password-errors" :errors="failure?.errorsOf('password') ?? []" />
        </div>
        <div class="login__options">
          <div class="login__remember">
            <Checkbox v-model="rememberMe" input-id="login-remember" binary />
            <label for="login-remember">{{ t('web.login.rememberMe') }}</label>
          </div>
          <LanguageSwitcher />
        </div>
        <Message v-if="message" severity="error" class="login__message">{{ message }}</Message>
        <Button type="submit" :label="t('web.login.submit')" :loading="busy" fluid />
      </form>
      <footer class="login__footer">
        <a :href="APK_DOWNLOAD_PATH" download>{{ t('web.login.downloadApp') }}</a>
      </footer>
    </section>
  </main>
</template>

<style scoped>
.login {
  display: grid;
  place-items: center;
  min-height: 100vh;
  padding: var(--app-space-4);
  background: var(--app-nav-background);
}

.login__card {
  width: min(100%, 24rem);
  padding: var(--app-space-6) var(--app-space-5) var(--app-space-5);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.login__brand {
  text-align: center;
  margin-bottom: var(--app-space-5);
}

.login__brand h1 {
  margin: var(--app-space-2) 0 0;
}

.login__brand p {
  margin: 0;
  color: var(--app-text-muted);
  font-size: 0.875rem;
}

.login__form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.login__field {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.login__field label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.login__options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-3);
  flex-wrap: wrap;
}

.login__remember {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
}

.login__footer {
  margin-top: var(--app-space-4);
  text-align: center;
  font-size: 0.875rem;
}
</style>
