<script setup lang="ts">
import { ref } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { FormActions, FormStatus, required, useForm, type Validator } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { UiMessage, UiTextField } from '@/shared/ui';

/**
 * W23.5: changing the own password – current password, the new one twice – with the rules and texts of the forced
 * change (W01.3): the rules are the server's (D13), a wrong current password is its field error. Afterwards the server
 * ends the user's other web sessions; access tokens stay valid (D15). The message says both.
 */
interface PasswordValues {
  currentPassword: string;
  newPassword: string;
  repeatedPassword: string;
}

const EMPTY: PasswordValues = { currentPassword: '', newPassword: '', repeatedPassword: '' };

const { t } = useText();
const session = useSessionStore();
const changed = ref(false);

const sameAsNew: Validator = (value, { values }) => (value !== (values as PasswordValues).newPassword
  ? { code: 'REPEAT_MISMATCH', key: textKey('web.password.mismatch') } : undefined);

const form = useForm({
  id: 'profile-password',
  initial: EMPTY,
  rules: { currentPassword: [required()], newPassword: [required()], repeatedPassword: [required(), sameAsNew] },
  save: async (values) => {
    await session.changePassword(values.currentPassword, values.newPassword);
    return true;
  },
});

async function submit(): Promise<void> {
  changed.value = false;
  if (await form.submit() === true) {
    form.load(EMPTY);
    changed.value = true;
  }
}

function reset(): void {
  form.load(EMPTY);
}
</script>

<template>
  <section class="password-form" aria-labelledby="profile-password-title">
    <h2 id="profile-password-title" class="password-form__title">{{ t('web.profile.password') }}</h2>
    <form class="password-form__fields" novalidate @submit.prevent="submit">
      <UiTextField v-bind="form.bind('currentPassword')" :label="t('web.password.current')" type="password"
        autocomplete="current-password" />
      <UiTextField v-bind="form.bind('newPassword')" :label="t('web.password.new')" type="password"
        autocomplete="new-password" />
      <UiTextField v-bind="form.bind('repeatedPassword')" :label="t('web.password.repeat')" type="password"
        autocomplete="new-password" />
      <FormStatus :form="form" />
      <div role="status">
        <UiMessage v-if="changed" tone="info">{{ t('web.profile.passwordChanged') }}</UiMessage>
      </div>
      <FormActions :form="form" :save-label="t('web.password.submit')" :cancel-label="t('web.profile.discard')"
        @cancel="reset" />
    </form>
  </section>
</template>

<style scoped>
.password-form,
.password-form__fields {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.password-form__title {
  margin: 0;
  font-size: 1.125rem;
}
</style>
