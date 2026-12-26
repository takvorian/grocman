<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { api, call, type UserResponse } from '@/api';
import { useDeletion } from '@/shared/composables/deletion';
import { navigateAfterSave, type LeaveRequests } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import {
  booleanFilter, DataTable, listColumns, listHeaders, multiChoiceFilter, pageParams, useListView,
} from '@/shared/list';
import { UiButton, UiMessage, UiPageHeader, type MenuEntry } from '@/shared/ui';
import { useLanguageName, useRoles } from './choices';
import { useOwnAccount } from './ownAccount';
import { UsersRoute } from './routeNames';
import UserCreateDialog from './UserCreateDialog.vue';
import UsersNav from './UsersNav.vue';

/**
 * W24.1: the users – user name, display name, e-mail, roles, language, active, last sign-in – with search, the
 * filters "active" and "roles" (users holding any of the chosen ones), sorting, remembered view and CSV export; the column "web sign-in" tells technical users (no password)
 * apart. The user name opens the user, "new" opens the create dialog.
 * W24.4: a refused deletion (the last administrator) shows the server's reason.
 */
const { t } = useText();
const router = useRouter();
const deletion = useDeletion();
const own = useOwnAccount();
const languageName = useLanguageName();
const roles = useRoles();
const creating = ref(false);

onMounted(() => roles.load());

const columns = listColumns<UserResponse>()([
  { key: 'username', label: textKey('web.users.username'), value: (user) => user.username, sortField: 'username',
    hideable: false },
  { key: 'displayName', label: textKey('web.users.displayName'), value: (user) => user.displayName,
    sortField: 'displayName' },
  { key: 'email', label: textKey('web.users.email'), value: (user) => user.email },
  { key: 'roles', label: textKey('web.users.roles'), value: (user) => user.roles.map((role) => role.name).join(', ') },
  { key: 'language', label: textKey('web.users.language'), value: (user) => languageName(user.language) },
  { key: 'active', label: textKey('web.users.active'), type: 'boolean', value: (user) => user.active,
    sortField: 'active' },
  // W24.1: "no" marks a technical user without password (access tokens only), also in the CSV export
  { key: 'webSignIn', label: textKey('web.users.webSignIn'), type: 'boolean', value: (user) => user.passwordSet },
  { key: 'lastLoginAt', label: textKey('web.users.lastLoginAt'), type: 'dateTime', value: (user) => user.lastLoginAt,
    sortField: 'lastLoginAt' },
]);

function actions(user: UserResponse): MenuEntry[] {
  return [
    { kind: 'action', id: 'edit', label: t('web.users.editAction'), icon: 'edit',
      select: () => void router.push({ name: UsersRoute.USER_EDIT, params: { id: user.id } }) },
    { kind: 'action', id: 'delete', label: t('web.users.delete'), icon: 'delete',
      select: () => void remove(user) },
  ];
}

/** W24.1: deleting a user; the own account only after a question that says it signs one out. */
async function remove(user: UserResponse): Promise<void> {
  if (!(await own.confirmDelete(user.id))) {
    return;
  }
  await deletion.remove({ name: user.username, version: user.version,
    send: (headers) => call(api.deleteUser({ path: { id: user.id }, headers })),
    done: async () => {
      if (await own.follow(user.id)) {
        await list.reload();
      }
    },
    refresh: () => list.reload() });
}

const list = useListView({
  viewKey: 'users.list',
  title: textKey('web.users.title'),
  search: textKey('web.users.search'),
  columns,
  rowKey: (user) => user.id,
  defaultSort: { field: 'username', direction: 'asc' },
  filters: {
    active: booleanFilter(textKey('web.users.active'),
      { yes: textKey('web.list.activeOnly'), no: textKey('web.list.inactiveOnly') }),
    roles: multiChoiceFilter(textKey('web.users.roles'), () => roles.options.value),
  },
  rowActions: actions,
  load: (query, signal) => call(api.listUsers({
    query: {
      ...pageParams(query),
      q: query.search || undefined,
      active: query.filters.active ?? undefined,
      roleId: query.filters.roles.length === 0 ? undefined : query.filters.roles.map(Number),
    },
    signal, headers: listHeaders(query),
  })),
});

/** M1-W0 (4): a link or Back the user chose while the dialog saved wins over opening the new user. */
async function created(user: UserResponse, save: LeaveRequests): Promise<void> {
  creating.value = false;
  await navigateAfterSave(save, router, { name: UsersRoute.USER_EDIT, params: { id: user.id } });
}
</script>

<template>
  <UiPageHeader :title="t('web.users.title')">
    <template #actions>
      <UiButton icon="add" :label="t('web.users.new')" @click="creating = true" />
    </template>
  </UiPageHeader>
  <UsersNav />
  <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
    @dismiss="deletion.dismiss()">
    {{ deletion.message.value }}
  </UiMessage>
  <DataTable :list="list">
    <template #cell-username="{ row, text }">
      <RouterLink :to="{ name: UsersRoute.USER_EDIT, params: { id: row.id } }">{{ text }}</RouterLink>
    </template>
  </DataTable>
  <UserCreateDialog :open="creating" :refresh="() => list.reload()" @close="creating = false" @created="created" />
</template>
