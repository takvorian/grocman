<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, call, ErrorCode, ifMatch, isApiError, type UserResponse } from '@/api';
import { AccessTokens, DISPLAY_NAME_MAX_LENGTH, EMAIL_MAX_LENGTH, type TokenSource } from '@/shared/account';
import { confirm } from '@/shared/composables/confirmation';
import { useDeletion } from '@/shared/composables/deletion';
import { keepingFocus } from '@/shared/composables/focusReturn';
import {
  FormActions, FormStatus, maxLength, navigateAfterSave, patchBody, RecordUnavailable, required, TRY_AGAIN,
  useForm, useRecordRefresh, useRoutedRecord, useStoredMessages, type FormState, type StoredText,
} from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { UiButton, UiCheckbox, UiMessage, UiMultiSelect, UiPageHeader, UiSelectField, UiTextField } from '@/shared/ui';
import { useLanguageOptions, useRoles } from './choices';
import { useOwnAccount } from './ownAccount';
import { UsersRoute } from './routeNames';
import UserPasswordDialog from './UserPasswordDialog.vue';
import UsersNav from './UsersNav.vue';

/**
 * W24.1: one user – display name, e-mail, language, roles, active – with the password set or removed by the
 * administrator (a user without password is a technical user, W24.1) and the user's access tokens (W24.2). The user
 * name cannot change (D22 d). W24.4: what would leave no administrator who can sign in is refused by the server; its
 * reason is shown and the page stays usable. The own account: what would sign oneself out or end the access to this page
 * is asked first, and after every change the session follows (rights, name in the user menu). A user that does not exist
 * (any more) – a stale link, or deleted meanwhile – shows `RecordUnavailable` (W00.7), whichever request found out;
 * so does a user that could not be loaded, with "try again".
 */
interface UserForm {
  displayName: string;
  email: string;
  language: string;
  roleIds: string[];
  active: boolean;
}

const { t, locale } = useText();
const messages = useStoredMessages();
const format = useFormat();
const route = useRoute();
const router = useRouter();
const languages = useLanguageOptions();
const roles = useRoles();
const deletion = useDeletion();
const own = useOwnAccount();
const user = ref<UserResponse>();
const passwordDialog = ref(false);
/** Why the last password action was refused (W24.4), shown until the next one. */
const passwordMessage = shallowRef<StoredText>();
const passwordBusy = ref(false);
const PASSWORD_MESSAGE_ID = 'user-password-message';

/** 409 (changed meanwhile) and 422 (W24.4, the last administrator): a message on the page; the rest goes on. */
const REFUSALS = [409, 422];

/** The remembered view of the token list (W00.6). */
const TOKENS_VIEW = 'users.tokens';

const EMPTY: UserForm = { displayName: '', email: '', language: '', roleIds: [], active: true };

function toForm(response: UserResponse): FormState<UserForm> {
  user.value = response;
  return {
    values: {
      displayName: response.displayName, email: response.email ?? '', language: response.language ?? '',
      roleIds: response.roles.map((role) => String(role.id)), active: response.active,
    },
    version: response.version,
  };
}

const record = useRoutedRecord({
  idParam: route.params.id,
  reload: load,
  onGone: () => {
    passwordDialog.value = false;
    form.reset();
  },
});
const { id } = record;

async function load(): Promise<void> {
  const response = await record.load(() => call(api.getUser({ path: { id } })));
  if (response !== undefined) {
    const state = toForm(response);
    form.load(state.values, state.version);
  }
}

const form = useForm({
  id: 'user-edit',
  initial: EMPTY,
  rules: {
    displayName: [required(), maxLength(DISPLAY_NAME_MAX_LENGTH)],
    email: [maxLength(EMAIL_MAX_LENGTH)],
    roleIds: [required()],
  },
  unordered: ['roleIds'],
  save: (_values, { version, changes }) => {
    const { roleIds, ...rest } = changes;
    return record.guard(() => call(api.updateUser({ path: { id }, body: {
      ...patchBody(rest, ['email', 'language']),
      ...(roleIds === undefined ? {} : { roleIds: roleIds.map(Number) }),
      version,
    } })));
  },
  saved: toForm,
  reload: load,
});

/** After a deletion that did not happen, or whose answer was lost: the current user, without losing input. */
const refresh = useRecordRefresh<UserResponse, UserForm>({
  routed: record,
  record: user,
  form,
  read: () => call(api.getUser({ path: { id } })),
  values: (response) => toForm(response).values,
  counts: ({ lastLoginAt }) => ({ lastLoginAt }),
});

/**
 * A password action changed the user (new version, password state) but none of the fields: the form takes the new
 * state and keeps the user's unsaved input and its messages on top of it.
 */
function adopt(response: UserResponse): void {
  const state = toForm(response);
  form.rebase(state.values, state.version);
}

const tokens: TokenSource = {
  list: (query, signal, headers) => call(api.listUserTokens({ path: { userId: id }, query, signal, headers })),
  create: (body) => call(api.createUserToken({ path: { userId: id }, body })),
  revoke: async (tokenId) => {
    await call(api.revokeUserToken({ path: { userId: id, tokenId } }));
  },
};

const lastLogin = computed(() => (user.value?.lastLoginAt === undefined ? t('web.users.neverSignedIn')
  : format.dateTime(user.value.lastLoginAt)));

onMounted(async () => {
  await Promise.all([load(), roles.load()]);
});

async function submit(): Promise<void> {
  const change = { deactivates: user.value?.active === true && !form.values.active,
    roleIds: form.values.roleIds.map(Number) };
  if (!(await own.confirmChange(id, change, roles.roles.value))) {
    return;
  }
  if (await form.submit() !== undefined && await own.follow(id)) {
    await navigateAfterSave(form, router, { name: UsersRoute.USERS });
  }
}

async function openPasswordDialog(): Promise<void> {
  if (await own.confirmPasswordChange(id)) {
    passwordDialog.value = true;
  }
}

function backToList(): void {
  void router.push({ name: UsersRoute.USERS });
}

async function passwordSet(response: UserResponse): Promise<void> {
  passwordDialog.value = false;
  passwordMessage.value = undefined;
  adopt(response);
  await own.follow(id);
}

/**
 * The password dialog met a 409 (the user changed meanwhile): the page shows the current state. Unsaved input of the
 * page is discarded only after the usual question (W00.7); kept, it stays on the old version, so its save meets the
 * conflict too and offers "reload".
 */
async function reloadAfterConflict(): Promise<void> {
  passwordDialog.value = false;
  if (await form.confirmDiscard()) {
    await load();
  } else {
    passwordMessage.value = { key: textKey('web.users.passwordConflict') };
  }
}

/** W24.1: the user becomes a technical user; W24.4: refused for the last administrator who can sign in. */
async function removePassword(): Promise<void> {
  const current = user.value;
  if (current === undefined || passwordBusy.value) {
    return;
  }
  const confirmed = own.isSelf(id) ? await own.confirmPasswordChange(id) : await confirm({
    title: textKey('web.users.removePasswordTitle'), message: textKey('web.users.removePasswordMessage'),
    args: [current.username], confirm: textKey('web.users.removePassword'), cancel: textKey('web.confirm.cancel'),
    destructive: true,
  });
  if (!confirmed) {
    return;
  }
  await keepingFocus(() => sendPasswordRemoval(current),
    () => (passwordMessage.value === undefined ? undefined : PASSWORD_MESSAGE_ID));
}

async function sendPasswordRemoval(current: UserResponse): Promise<void> {
  passwordBusy.value = true;
  passwordMessage.value = undefined;
  const language = locale.value; // of the server's message in the answer
  try {
    const response = await record.run(() => call(api.removeUserPassword({ path: { id },
      headers: ifMatch(form.version.value ?? current.version) })));
    if (response !== undefined) {
      adopt(response);
      await own.follow(id);
    }
  } catch (error) {
    if (!isApiError(error) || !REFUSALS.includes(error.status)) {
      throw error;
    }
    passwordMessage.value = error.code === ErrorCode.CONCURRENT_MODIFICATION
      ? { key: textKey('web.users.passwordConflict') } : { text: error.detail, language };
  } finally {
    passwordBusy.value = false;
  }
}

async function removeUser(): Promise<void> {
  const current = user.value;
  if (current === undefined || !(await own.confirmDelete(id))) {
    return;
  }
  await deletion.remove({ name: current.username, version: form.version.value ?? current.version,
    send: (headers) => call(api.deleteUser({ path: { id }, headers })),
    done: async () => {
      if (await own.follow(id)) {
        await router.push({ name: UsersRoute.USERS });
      }
    },
    refresh });
}
</script>

<template>
  <RecordUnavailable v-if="record.unavailable.value" :record="record" :to="{ name: UsersRoute.USERS }" />
  <template v-else>
    <UiPageHeader :title="user === undefined ? t('web.users.edit') : t('web.users.editTitle', [user.username])">
      <template #actions>
        <UiButton v-if="user !== undefined" variant="danger" icon="delete" :label="t('web.users.delete')"
          :disabled="deletion.busy.value" @click="removeUser" />
      </template>
    </UiPageHeader>
    <UsersNav />
    <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
      @dismiss="deletion.dismiss()">
      {{ deletion.message.value }}
    </UiMessage>
    <p v-if="user === undefined">{{ t('web.users.loading') }}</p>
    <div v-else class="user-edit">
      <form class="user-edit__form" novalidate @submit.prevent="submit">
        <dl class="user-edit__facts">
          <dt>{{ t('web.users.username') }}</dt>
          <dd>{{ user.username }}</dd>
          <dt>{{ t('web.users.lastLoginAt') }}</dt>
          <dd>{{ lastLogin }}</dd>
        </dl>
        <UiTextField v-bind="form.bind('displayName')" :label="t('web.users.displayName')" autocomplete="off" />
        <UiTextField v-bind="form.bind('email')" :label="t('web.users.email')" type="email" autocomplete="off" />
        <UiSelectField v-bind="form.bind('language')" :label="t('web.users.language')" :options="languages"
          :placeholder="t('web.users.defaultLanguage')" />
        <UiMultiSelect v-bind="form.bind<readonly string[]>('roleIds')" :label="t('web.users.roles')" :options="roles.options.value" />
        <UiCheckbox v-bind="form.bind<boolean>('active')" :label="t('web.users.active')" />
        <FormStatus :form="form" />
        <FormActions :form="form" @cancel="backToList" />
      </form>

      <section class="user-edit__password" aria-labelledby="user-password-title" tabindex="-1"
        data-focus-home>
        <h2 id="user-password-title" class="user-edit__title">{{ t('web.users.password') }}</h2>
        <p v-if="!user.passwordSet">{{ t('web.users.technicalExplained') }}</p>
        <p v-else-if="user.mustChangePassword">{{ t('web.users.passwordPending') }}</p>
        <p v-else>{{ t('web.users.passwordIsSet') }}</p>
        <div v-if="passwordMessage !== undefined" :id="PASSWORD_MESSAGE_ID" tabindex="-1">
          <UiMessage :dismiss-label="t('web.list.dismiss')" @dismiss="passwordMessage = undefined">
            {{ messages.text(passwordMessage, TRY_AGAIN) }}
          </UiMessage>
        </div>
        <div class="user-edit__buttons">
          <UiButton variant="secondary" :label="t('web.users.setPassword')" @click="openPasswordDialog" />
          <UiButton v-if="user.passwordSet" variant="secondary" :label="t('web.users.removePassword')"
            :busy="passwordBusy" @click="removePassword" />
        </div>
      </section>

      <AccessTokens :source="tokens" :view-key="TOKENS_VIEW" />

      <UserPasswordDialog :open="passwordDialog" :user-id="id" :username="user.username"
        :version="form.version.value ?? user.version" @close="passwordDialog = false" @saved="passwordSet"
        @outdated="reloadAfterConflict" @gone="record.markGone()" />
    </div>
  </template>
</template>

<style scoped>
.user-edit {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-6);
  max-width: 60rem;
}

.user-edit__form,
.user-edit__password {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.user-edit__facts {
  display: grid;
  grid-template-columns: max-content 1fr;
  gap: var(--app-space-1) var(--app-space-4);
  margin: 0;
}

.user-edit__facts dt {
  color: var(--app-text-muted);
}

.user-edit__facts dd {
  margin: 0;
}

.user-edit__title {
  margin: 0;
  font-size: 1.125rem;
}

.user-edit__password p {
  margin: 0;
}

.user-edit__buttons {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}
</style>
