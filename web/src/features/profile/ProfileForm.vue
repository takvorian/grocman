<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import { api, call, type MeResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { DISPLAY_NAME_MAX_LENGTH, EMAIL_MAX_LENGTH } from '@/shared/account';
import { FormActions, FormStatus, maxLength, patchBody, required, useForm, type FormState } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiMessage, UiTextField } from '@/shared/ui';

/**
 * W23.5: the own display name and e-mail (`PATCH /me`), saved with the version the form was loaded with. The user also
 * changes without this form (the language switch on this page, a refresh of the session): the form then takes the
 * newer version only if the user's display name and e-mail are still the ones it was loaded with, keeping any input
 * and its messages (a language switch translates them, Q-I18N-3);
 * otherwise someone changed them meanwhile (another tab), and a dirty form keeps its version, so its save is a conflict
 * (409, "reload") instead of overwriting that change.
 */
interface ProfileValues {
  displayName: string;
  email: string;
}

const { t } = useText();
const session = useSessionStore();
const saved = ref(false);

const EMPTY: ProfileValues = { displayName: '', email: '' };

function toForm(user: MeResponse): FormState<ProfileValues> {
  return { values: { displayName: user.displayName, email: user.email ?? '' }, version: user.version };
}

/** The values the form was loaded with (the server's state at its version). */
let loadedValues: ProfileValues = EMPTY;

function show(user: MeResponse): void {
  const state = toForm(user);
  loadedValues = state.values;
  form.load(state.values, state.version);
}

function sameAsLoaded(values: ProfileValues): boolean {
  return values.displayName === loadedValues.displayName && values.email === loadedValues.email;
}

const form = useForm({
  id: 'profile',
  initial: EMPTY,
  rules: { displayName: [required(), maxLength(DISPLAY_NAME_MAX_LENGTH)], email: [maxLength(EMAIL_MAX_LENGTH)] },
  save: (_values, { version, changes }) => call(api.updateProfile({ body: {
    ...patchBody(changes, ['email']), version,
  } })),
  saved: (user) => {
    session.user = user; // the user menu shows the new name at once
    const state = toForm(user);
    loadedValues = state.values;
    return state;
  },
  reload: async () => {
    await session.refresh();
    if (session.user !== null) {
      show(session.user);
    }
  },
});

onMounted(() => {
  if (session.user !== null) {
    show(session.user);
  }
});

/**
 * The user changed outside this form. An untouched form shows the new state. With input, the form moves to the new
 * version (keeping the input) only when the fields are as loaded; else it stays on its version (the save is a 409).
 */
watch(() => session.user, (user) => {
  if (user === null || form.busy.value || user.version === form.version.value) {
    return;
  }
  if (!form.dirty.value) {
    show(user);
  } else if (sameAsLoaded(toForm(user).values)) {
    const state = toForm(user);
    loadedValues = state.values;
    form.rebase(state.values, state.version);
  }
});

async function submit(): Promise<void> {
  saved.value = false;
  saved.value = await form.submit() !== undefined;
}

function reset(): void {
  saved.value = false;
  form.reset();
}
</script>

<template>
  <section class="profile-form" aria-labelledby="profile-personal">
    <h2 id="profile-personal" class="profile-form__title">{{ t('web.profile.personal') }}</h2>
    <form class="profile-form__fields" novalidate @submit.prevent="submit">
      <UiTextField v-bind="form.bind('displayName')" :label="t('web.profile.displayName')" autocomplete="name" />
      <UiTextField v-bind="form.bind('email')" :label="t('web.profile.email')" type="email" autocomplete="email" />
      <FormStatus :form="form" />
      <div role="status">
        <UiMessage v-if="saved && !form.dirty.value" tone="info">{{ t('web.profile.saved') }}</UiMessage>
      </div>
      <FormActions :form="form" :cancel-label="t('web.profile.discard')" @cancel="reset" />
    </form>
  </section>
</template>

<style scoped>
.profile-form,
.profile-form__fields {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.profile-form__title {
  margin: 0;
  font-size: 1.125rem;
}
</style>
