import { useSessionStore } from '@/app/stores/session';
import type { PageAccess } from '@/shared/composables/pageAccess';
import { useReachable } from './reachable';

/**
 * Q-SEC-7: the session and the navigation table for the shared parts of a page, which know neither. Call it in setup.
 */
export function usePageAccess(): PageAccess {
  const session = useSessionStore();
  return { holdsAny: (permissions) => session.holdsAny(permissions), leadsTo: useReachable(),
    userId: () => session.user?.id };
}
