import type { Permission } from '@/api';

/**
 * Q-SEC-7: what the signed-in user may do, for parts of pages that several features show (`@/shared/stock`,
 * `@/shared/journal`). The page hands it in (`usePageAccess` of the navigation); everything is reactive to the session.
 */
export interface PageAccess {
  /** The user holds one of the permissions. */
  holdsAny(permissions: readonly Permission[]): boolean;
  /** The page of this route exists and the user may open it; `params` are any values for those of its path. */
  leadsTo(route: string, params?: Readonly<Record<string, number>>): boolean;
  /** Who is signed in, if anybody. */
  userId(): number | undefined;
}
