<script setup lang="ts">
import { computed, onMounted } from 'vue';
import { api, call, type UserResponse } from '@/api';
import { readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import { FormActions, FormStatus, maxLength, required, useForm, type LeaveRequests } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { UiDialog, UiMultiSelect, UiSelectField, UiTextField } from '@/shared/ui';
import { useLanguageOptions, useRoles } from './choices';
import { DISPLAY_NAME_MAX_LENGTH, EMAIL_MAX_LENGTH, sameAs, usePasswordRules } from '@/shared/account';
import { USERNAME_MAX_LENGTH } from './limits';

/**
 * W24.1: a new user. With a password the user must change it at the first sign-in; without one it is a technical user
 * who works only with access tokens (W24.2). The user name is final once created (D22 d); its rules are the server's
 * (D11), shown at the field, a taken name too. The initial password is typed twice; its hint names the password rules
 * (D13).
 */
const props = defineProps<{
  open: boolean;
  /** Reads the list again: given up after a lost answer, the user may have been created. */
  refresh: () => Promise<void>;
}>();
const emit = defineEmits<{ close: []; created: [user: UserResponse, save: LeaveRequests] }>();
const { t } = useText();
const languages = useLanguageOptions();
const roles = useRoles();
const rules = usePasswordRules('ofUser');
/** Two translated sentences: what the initial password means, then its rules. */
const passwordHint = computed(() => `${t('web.users.initialPasswordHint')} ${rules.value}`);

interface NewUser {
  username: string;
  displayName: string;
  email: string;
  language: string;
  roleIds: string[];
  password: string;
  repeatedPassword: string;
}

const EMPTY: NewUser = { username: '', displayName: '', email: '', language: '', roleIds: [], password: '', repeatedPassword: '' };

const form = useForm({
  id: 'user-create',
  initial: EMPTY,
  rules: {
    username: [required(), maxLength(USERNAME_MAX_LENGTH)],
    displayName: [required(), maxLength(DISPLAY_NAME_MAX_LENGTH)],
    email: [maxLength(EMAIL_MAX_LENGTH)],
    roleIds: [required()],
    repeatedPassword: [required(), sameAs('password')],
  },
  labels: { username: textKey('web.users.username'), roleIds: textKey('web.users.roles') },
  unordered: ['roleIds'],
  save: (values) => call(api.createUser({ body: {
    username: values.username.trim(),
    displayName: values.displayName.trim(),
    roleIds: values.roleIds.map(Number),
    ...(values.email.trim() === '' ? {} : { email: values.email.trim() }),
    ...(values.language === '' ? {} : { language: values.language }),
    ...(values.password === '' ? {} : { password: values.password }),
  } })),
});

onMounted(() => roles.load());

async function close(): Promise<void> {
  if (await form.confirmDiscard()) {
    emit('close');
    readAgainAfterLostAnswer(form.takeLostAnswer(), props.refresh);
  }
}

async function submit(): Promise<void> {
  const user = await form.submit();
  if (user !== undefined) {
    form.load(EMPTY);
    emit('created', user, form);
  }
}
</script>

<template>
  <UiDialog :open="open" :title="t('web.users.new')" :close-label="t('web.dialog.close')" @close="close">
    <form class="user-form" novalidate @submit.prevent="submit">
      <UiTextField v-bind="form.bind('username')" :label="t('web.users.username')"
        :hint="t('web.users.usernameHint')" autocomplete="off" autocapitalize="none" :spellcheck="false" />
      <UiTextField v-bind="form.bind('displayName')" :label="t('web.users.displayName')" autocomplete="off" />
      <UiTextField v-bind="form.bind('email')" :label="t('web.users.email')" type="email" autocomplete="off" />
      <UiSelectField v-bind="form.bind('language')" :label="t('web.users.language')" :options="languages"
        :placeholder="t('web.users.defaultLanguage')" />
      <UiMultiSelect v-bind="form.bind<readonly string[]>('roleIds')" :label="t('web.users.roles')" :options="roles.options.value" />
      <UiTextField v-bind="form.bind('password')" :label="t('web.users.initialPassword')" type="password"
        :hint="passwordHint" autocomplete="new-password" />
      <UiTextField v-if="form.values.password !== ''" v-bind="form.bind('repeatedPassword')"
        :label="t('web.users.repeatPassword')" type="password" autocomplete="new-password" />
      <FormStatus :form="form" />
      <FormActions :form="form" :save-label="t('web.users.create')" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.user-form {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
