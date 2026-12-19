import type { LocationQueryValue, RouteLocationRaw } from 'vue-router';

/** Names of the routes of the shell itself; feature routes are named in the navigation table. */
export const ShellRoute = {
  LOGIN: 'login',
  PASSWORD_CHANGE: 'passwordChange',
  HOME: 'home',
  NOT_FOUND: 'notFound',
} as const;

/** Query parameter that carries the page to open after sign-in or password change. */
export const REDIRECT_QUERY = 'redirect';

/**
 * The page to open after sign-in: only a path inside the application (`/…`, not `//host`), else the start page; a
 * crafted link cannot send the user to another site.
 */
export function safeRedirect(target: LocationQueryValue | LocationQueryValue[] | undefined): RouteLocationRaw {
  const value = Array.isArray(target) ? target[0] : target;
  if (typeof value === 'string' && value.startsWith('/') && !value.startsWith('//') && !value.startsWith('/\\')) {
    return value;
  }
  return { name: ShellRoute.HOME };
}
