<script setup lang="ts">
import { api, call, ErrorCode, isApiError, type UserResponse } from '@/api';
import { sameAs, usePasswordRules } from '@/shared/account';
import { FormActions, FormStatus, required, useForm } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiDialog, UiTextField } from '@/shared/ui';

/**
 * W24.1: an administrator sets a user's password without knowing the old one; the user must change it at the next
 * sign-in, and the user's web sessions end (D22 i). The password rules are the server's (D13), shown at the field; it
 * is typed twice, so that a typing error does not lock the user out. `gone`: the user no longer exists (404); the page
 * says so instead of the dialog.
 */
const props = defineProps<{ open: boolean; userId: number; username: string; version: number }>();
const emit = defineEmits<{ close: []; saved: [user: UserResponse]; outdated: []; gone: [] }>();
const { t } = useText();
const rules = usePasswordRules('ofUser');

const EMPTY = { password: '', repeatedPassword: '' };

const form = useForm({
  id: 'user-password',
  initial: EMPTY,
  rules: { password: [required()], repeatedPassword: [required(), sameAs('password')] },
  save: async (values) => {
    try {
      return await call(api.setUserPassword({ path: { id: props.userId },
        body: { password: values.password, version: props.version } }));
    } catch (error) {
      if (isApiError(error, ErrorCode.NOT_FOUND)) {
        form.load(EMPTY);
        emit('gone');
      }
      throw error;
    }
  },
  reload: () => {
    form.load(EMPTY);
    emit('outdated');
    return Promise.resolve();
  },
});

async function close(): Promise<void> {
  if (await form.confirmDiscard()) {
    form.load(EMPTY);
    emit('close');
  }
}

async function submit(): Promise<void> {
  const user = await form.submit();
  if (user !== undefined) {
    form.load(EMPTY);
    emit('saved', user);
  }
}
</script>

<template>
  <UiDialog :open="open" :title="t('web.users.setPasswordTitle', [username])" :close-label="t('web.dialog.close')"
    @close="close">
    <form class="password-dialog" novalidate @submit.prevent="submit">
      <p class="password-dialog__intro">{{ t('web.users.setPasswordIntro') }}</p>
      <UiTextField v-bind="form.bind('password')" :label="t('web.users.newPassword')" type="password" :hint="rules"
        autocomplete="new-password" />
      <UiTextField v-bind="form.bind('repeatedPassword')" :label="t('web.password.repeat')" type="password"
        autocomplete="new-password" />
      <FormStatus :form="form" />
      <FormActions :form="form" :save-label="t('web.users.setPassword')" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.password-dialog {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.password-dialog__intro {
  margin: 0;
}
</style>
