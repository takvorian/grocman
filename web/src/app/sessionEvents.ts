import type { Router } from 'vue-router';
import type { ApiEvents } from '@/api';
import { REDIRECT_QUERY, ShellRoute } from './router/names';

/** What the reactions need of the session store. */
export interface ExpiringSession {
  readonly signedIn: boolean;
  expire(): Promise<void>;
  refresh(): Promise<void>;
}

/**
 * Reactions to session answers of any request: an expired session leads to the sign-in page and back to the same page
 * afterwards; a pending password change (e.g. set by an administrator meanwhile) to the password page (W01.3).
 */
export function createSessionEvents(session: ExpiringSession, router: Router): ApiEvents {
  const target = () => ({ [REDIRECT_QUERY]: router.currentRoute.value.fullPath });
  return {
    onUnauthenticated() {
      if (!session.signedIn) {
        return;
      }
      const query = target();
      void session.expire().then(() => router.push({ name: ShellRoute.LOGIN, query }));
    },
    onPasswordChangeRequired() {
      const query = target();
      void session.refresh().then(() => router.push({ name: ShellRoute.PASSWORD_CHANGE, query }));
    },
  };
}
