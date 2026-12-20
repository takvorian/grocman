<script setup lang="ts">
import { useRouter } from 'vue-router';
import { api, call, type RoleResponse } from '@/api';
import { useDeletion } from '@/shared/composables/deletion';
import { textKey, useText } from '@/shared/i18n';
import { DataTable, listColumns, listHeaders, pageParams, useListView } from '@/shared/list';
import { UiButton, UiMessage, UiPageHeader, type MenuEntry } from '@/shared/ui';
import { UsersRoute } from './routeNames';
import UsersNav from './UsersNav.vue';

/**
 * W24.3: the roles with the number of their users; shipped roles (Q-SEC-6) are marked and cannot be deleted (D22 c),
 * so they offer no "delete". A refused deletion (role still assigned) shows the server's reason.
 */
const { t } = useText();
const router = useRouter();
const deletion = useDeletion();

const columns = listColumns<RoleResponse>()([
  { key: 'name', label: textKey('web.roles.name'), value: (role) => role.name, sortField: 'name', hideable: false },
  { key: 'userCount', label: textKey('web.roles.userCount'), type: 'number', value: (role) => role.userCount },
  { key: 'shipped', label: textKey('web.roles.shipped'), type: 'boolean', value: (role) => role.systemKey !== undefined },
]);

function actions(role: RoleResponse): MenuEntry[] {
  const open: MenuEntry = { kind: 'action', id: 'edit', label: role.editable ? t('web.roles.editAction') : t('web.roles.view'),
    icon: 'edit', select: () => void router.push({ name: UsersRoute.ROLE_EDIT, params: { id: role.id } }) };
  if (!role.deletable) {
    return [open];
  }
  return [open, { kind: 'action', id: 'delete', label: t('web.roles.delete'), icon: 'delete',
    select: () => void deletion.remove({ name: role.name, version: role.version,
      send: (headers) => call(api.deleteRole({ path: { id: role.id }, headers })),
      done: () => list.reload(), refresh: () => list.reload() }) }];
}

const list = useListView({
  viewKey: 'users.roles',
  title: textKey('web.roles.title'),
  columns,
  rowKey: (role) => role.id,
  defaultSort: { field: 'name', direction: 'asc' },
  rowActions: actions,
  load: (query, signal) => call(api.listRoles({ query: pageParams(query), signal, headers: listHeaders(query) })),
});
</script>

<template>
  <UiPageHeader :title="t('web.roles.title')">
    <template #actions>
      <UiButton icon="add" :label="t('web.roles.new')" @click="router.push({ name: UsersRoute.ROLE_NEW })" />
    </template>
  </UiPageHeader>
  <UsersNav />
  <UiMessage v-if="deletion.message.value !== undefined" :dismiss-label="t('web.list.dismiss')"
    @dismiss="deletion.dismiss()">
    {{ deletion.message.value }}
  </UiMessage>
  <DataTable :list="list">
    <template #cell-name="{ row, text }">
      <RouterLink :to="{ name: UsersRoute.ROLE_EDIT, params: { id: row.id } }">{{ text }}</RouterLink>
    </template>
  </DataTable>
</template>
