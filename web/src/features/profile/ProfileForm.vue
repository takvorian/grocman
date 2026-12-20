<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import { api, call, type MeResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { DISPLAY_NAME_MAX_LENGTH, EMAIL_MAX_LENGTH } from '@/shared/account';
import { FormActions, FormStatus, maxLength, patchBody, required, useForm, type FormState } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiMessage, UiTextField } from '@/shared/ui';

/**
 * W23.5: the own display name and e-mail (`PATCH /me`). The version sent is the latest this browser knows of the user:
 * a language switch on this page changes the user too, and must not make the next save a conflict; a change made in
 * another tab still is one (409, "reload").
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

function show(user: MeResponse): void {
  const state = toForm(user);
  form.load(state.values, state.version);
}

const form = useForm({
  id: 'profile',
  initial: EMPTY,
  rules: { displayName: [required(), maxLength(DISPLAY_NAME_MAX_LENGTH)], email: [maxLength(EMAIL_MAX_LENGTH)] },
  save: (_values, { changes }) => call(api.updateProfile({ body: {
    ...patchBody(changes, ['email']), version: session.user?.version,
  } })),
  saved: (user) => {
    session.user = user; // the user menu shows the new name at once
    return toForm(user);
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

/** The user changed elsewhere on this page (language): an untouched form follows. */
watch(() => session.user, (user) => {
  if (user !== null && !form.dirty.value && !form.busy.value) {
    show(user);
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
