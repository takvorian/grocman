/** Names of the routes of the shell itself; feature routes are named in the navigation table. */
export const ShellRoute = {
  LOGIN: 'login',
  PASSWORD_CHANGE: 'passwordChange',
  HOME: 'home',
  NO_ACCESS: 'noAccess',
  NOT_FOUND: 'notFound',
} as const;

/** Query parameter that carries the page to open after sign-in or password change. */
export const REDIRECT_QUERY = 'redirect';
