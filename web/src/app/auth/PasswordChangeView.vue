<script setup lang="ts">
import { computed, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRoute, useRouter } from 'vue-router';
import { ErrorCode, isApiError, type ApiError, type FieldError } from '@/api';
import { safeRedirect } from '@/app/router/guard';
import { REDIRECT_QUERY, ShellRoute } from '@/app/router/names';
import { useSessionStore } from '@/app/stores/session';
import { AppLogo, Button, FieldErrors, InputText, Message } from '@/shared/ui';

/**
 * W01.3, Q-SEC-8: the forced password change at first sign-in. The router keeps the user here until the password is
 * changed; the only other way out is signing out. The password rules are the server's (D13): its field errors are
 * shown at the fields.
 */
const CURRENT_FIELD = 'currentPassword';
const NEW_FIELD = 'newPassword';
const REPEAT_MISMATCH = 'REPEAT_MISMATCH';

const { t } = useI18n();
const route = useRoute();
const router = useRouter();
const session = useSessionStore();

const currentPassword = ref('');
const newPassword = ref('');
const repeatedPassword = ref('');
const busy = ref(false);
const failure = ref<ApiError | null>(null);
const repeatErrors = ref<FieldError[]>([]);

const currentErrors = computed(() => failure.value?.errorsOf(CURRENT_FIELD) ?? []);
const newErrors = computed(() => failure.value?.errorsOf(NEW_FIELD) ?? []);
/** A problem that is not about one field (e.g. lost connection); field errors stand at their fields. */
const generalMessage = computed(() => {
  const error = failure.value;
  if (error === null || error.code === ErrorCode.VALIDATION_FAILED) {
    return '';
  }
  return error.detail === '' ? t('web.password.unavailable') : error.detail;
});

function repeatMatches(): boolean {
  const matches = newPassword.value === repeatedPassword.value;
  repeatErrors.value = matches ? [] : [{ field: 'repeat', code: REPEAT_MISMATCH, message: t('web.password.mismatch') }];
  return matches;
}

async function submit(): Promise<void> {
  failure.value = null;
  if (!repeatMatches()) {
    return;
  }
  busy.value = true;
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
  <main class="password">
    <section class="password__card" aria-labelledby="password-title">
      <header class="password__brand">
        <AppLogo :size="48" />
        <h1 id="password-title">{{ t('web.password.title') }}</h1>
      </header>
      <p class="password__intro">{{ t('web.password.intro') }}</p>
      <form class="password__form" novalidate @submit.prevent="submit">
        <div class="password__field">
          <label for="password-current">{{ t('web.password.current') }}</label>
          <InputText
id="password-current" v-model="currentPassword" type="password" autocomplete="current-password"
            required fluid :invalid="currentErrors.length > 0" aria-describedby="password-current-errors" />
          <FieldErrors id="password-current-errors" :errors="currentErrors" />
        </div>
        <div class="password__field">
          <label for="password-new">{{ t('web.password.new') }}</label>
          <InputText
id="password-new" v-model="newPassword" type="password" autocomplete="new-password" required fluid
            :invalid="newErrors.length > 0" aria-describedby="password-new-errors" />
          <FieldErrors id="password-new-errors" :errors="newErrors" />
        </div>
        <div class="password__field">
          <label for="password-repeat">{{ t('web.password.repeat') }}</label>
          <InputText
id="password-repeat" v-model="repeatedPassword" type="password" autocomplete="new-password"
            required fluid :invalid="repeatErrors.length > 0" aria-describedby="password-repeat-errors" />
          <FieldErrors id="password-repeat-errors" :errors="repeatErrors" />
        </div>
        <Message v-if="generalMessage" severity="error">{{ generalMessage }}</Message>
        <Button type="submit" :label="t('web.password.submit')" :loading="busy" fluid />
        <Button type="button" :label="t('web.password.signOut')" severity="secondary" text fluid @click="signOut" />
      </form>
    </section>
  </main>
</template>

<style scoped>
.password {
  display: grid;
  place-items: center;
  min-height: 100vh;
  padding: var(--app-space-4);
  background: var(--app-nav-background);
}

.password__card {
  width: min(100%, 26rem);
  padding: var(--app-space-5);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
}

.password__brand {
  display: flex;
  align-items: center;
  gap: var(--app-space-3);
}

.password__brand h1 {
  margin: 0;
}

.password__intro {
  color: var(--app-text-muted);
}

.password__form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.password__field {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.password__field label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}
</style>
