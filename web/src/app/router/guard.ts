import type { RouteLocationNormalized, RouteLocationRaw } from 'vue-router';
import { REDIRECT_QUERY, safeRedirect, ShellRoute } from './names';

/** What the guard needs to know about the session. */
export interface SessionState {
  /** Throws when the server cannot be reached or answers anything but the user or 401 (F1). */
  restore(): Promise<void>;
  readonly signedIn: boolean;
  readonly mustChangePassword: boolean;
}

/** Where the guard reports that the application could not start (F1: "server cannot be reached", with retry). */
export interface StartupState {
  fail(target: string): void;
}

function withRedirect(name: string, to: RouteLocationNormalized): RouteLocationRaw {
  return { name, query: { [REDIRECT_QUERY]: to.fullPath } };
}

/**
 * W01, Q-SEC-7: every navigation. Server not reachable → the startup failure with retry (never the sign-in page);
 * signed out → sign-in page keeping the target; pending password change → only the password page (W01.3). Pages
 * without permission open under their URL and show "no access" (the shell checks, H9); the server checks again (403).
 */
export async function guardNavigation(to: RouteLocationNormalized, session: SessionState, startup: StartupState):
  Promise<boolean | RouteLocationRaw> {
  try {
    await session.restore();
  } catch {
    startup.fail(to.fullPath);
    return false;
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
  return true;
}
