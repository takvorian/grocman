import type { LocationQueryValue, RouteLocationNormalized, RouteLocationRaw } from 'vue-router';
import type { Permission } from '@/api';
import { requiredPermissions } from '@/app/navigation/access';
import { REDIRECT_QUERY, ShellRoute } from './names';

/** What the guard needs to know about the session. */
export interface SessionState {
  restore(): Promise<void>;
  readonly signedIn: boolean;
  readonly mustChangePassword: boolean;
  holdsAny(permissions: readonly Permission[]): boolean;
}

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

function withRedirect(name: string, to: RouteLocationNormalized): RouteLocationRaw {
  return { name, query: { [REDIRECT_QUERY]: to.fullPath } };
}

/**
 * W01, Q-SEC-7: every navigation. Signed out → sign-in page keeping the target; pending password change → only the
 * password page (W01.3); a page without permission → "no access". The server checks again (403).
 */
export async function guardNavigation(to: RouteLocationNormalized, session: SessionState):
  Promise<true | RouteLocationRaw> {
  try {
    await session.restore();
  } catch {
    // Server not reachable: the sign-in page reports it when the user tries.
    return to.meta.public === true ? true : withRedirect(ShellRoute.LOGIN, to);
  }
  if (to.meta.public === true) {
    return session.signedIn ? safeRedirect(to.query[REDIRECT_QUERY]) : true;
  }
  if (!session.signedIn) {
    return withRedirect(ShellRoute.LOGIN, to);
  }
  if (session.mustChangePassword) {
    return to.name === ShellRoute.PASSWORD_CHANGE ? true : withRedirect(ShellRoute.PASSWORD_CHANGE, to);
  }
  if (to.name === ShellRoute.PASSWORD_CHANGE) {
    return safeRedirect(to.query[REDIRECT_QUERY]);
  }
  const permitted = requiredPermissions(to).every((permissions) => session.holdsAny(permissions));
  return permitted ? true : { name: ShellRoute.NO_ACCESS, replace: true };
}
