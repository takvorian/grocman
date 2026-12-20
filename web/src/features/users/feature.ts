import type { Permission } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { UsersRoute } from './routeNames';

/**
 * W24: users and roles, the tab "Users & roles" of the settings (W23.1). The settings frame (route `settings`) draws
 * the tab bar above every route whose name starts with `settingsUsers`; these pages draw their own header and the
 * sub-navigation between users and roles. Everything needs USER_ADMIN (the API's `x-required-permission`).
 */
const USER_ADMIN: readonly Permission[] = ['USER_ADMIN'];

export default defineFeature({
  name: 'users',
  routes: [
    { path: 'settings/users', name: UsersRoute.USERS, component: () => import('./UserListView.vue'),
      meta: { permissions: USER_ADMIN, titleKey: textKey('web.users.title') } },
    { path: 'settings/users/roles', name: UsersRoute.ROLES, component: () => import('./RoleListView.vue'),
      meta: { permissions: USER_ADMIN, titleKey: textKey('web.roles.title') } },
    { path: 'settings/users/roles/new', name: UsersRoute.ROLE_NEW, component: () => import('./RoleEditView.vue'),
      meta: { permissions: USER_ADMIN, titleKey: textKey('web.roles.new') } },
    { path: 'settings/users/roles/:id(\\d+)', name: UsersRoute.ROLE_EDIT, component: () => import('./RoleEditView.vue'),
      meta: { permissions: USER_ADMIN, titleKey: textKey('web.roles.edit') } },
    { path: 'settings/users/:id(\\d+)', name: UsersRoute.USER_EDIT, component: () => import('./UserEditView.vue'),
      meta: { permissions: USER_ADMIN, titleKey: textKey('web.users.edit') } },
  ],
});
