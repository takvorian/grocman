/**
 * The route names of W24, fixed with the settings frame (M0-W5): it draws its tab bar above every route whose name
 * starts with `settingsUsers`, the name of the tab "Users & roles".
 */
export const UsersRoute = {
  USERS: 'settingsUsers',
  USER_EDIT: 'settingsUsersEdit',
  ROLES: 'settingsUsersRoles',
  ROLE_NEW: 'settingsUsersRolesNew',
  ROLE_EDIT: 'settingsUsersRolesEdit',
} as const;
