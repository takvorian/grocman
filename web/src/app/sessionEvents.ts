import type { Router } from 'vue-router';
import type { ApiEvents } from '@/api';
import { REDIRECT_QUERY, ShellRoute } from './router/names';

/** What the reactions need of the session store. */
export interface ExpiringSession {
  readonly signedIn: boolean;
  readonly mustChangePassword: boolean;
  expire(): Promise<void>;
  refresh(): Promise<void>;
}

/**
 * Reactions to session answers of any request: an expired session leads to the sign-in page and back to the same page
 * afterwards; a pending password change (e.g. set by an administrator meanwhile) to the password page (W01.3). Both
 * react once however many requests fail at the same time (H7): one expiry, one `GET /me`, one navigation.
 */
export function createSessionEvents(session: ExpiringSession, router: Router): ApiEvents {
  const target = () => ({ [REDIRECT_QUERY]: router.currentRoute.value.fullPath });
  let passwordChangePending = false;

  return {
    onUnauthenticated() {
      if (!session.signedIn) {
        return; // not signed in (any more): expire() forgets the user synchronously, so a second 401 stops here
      }
      const query = target();
      void session.expire().then(() => router.push({ name: ShellRoute.LOGIN, query }));
    },
    onPasswordChangeRequired() {
      if (passwordChangePending || router.currentRoute.value.name === ShellRoute.PASSWORD_CHANGE) {
        return;
      }
      passwordChangePending = true;
      const query = target();
      void session.refresh()
        .then(() => router.push({ name: ShellRoute.PASSWORD_CHANGE, query }))
        .finally(() => {
          passwordChangePending = false;
        });
    },
  };
}
