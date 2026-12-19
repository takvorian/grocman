import type { Permission } from '@/api';

declare module 'vue-router' {
  interface RouteMeta {
    /** Open without sign-in (only the sign-in page). */
    public?: boolean;
    /** Shown without the shell (sign-in, password change). */
    bare?: boolean;
    /**
     * Q-SEC-7: the user needs at least one of these permissions; for routes of the navigation table the table's
     * permissions apply as well.
     */
    permissions?: readonly Permission[];
    /** Breadcrumb text of a page that is not in the navigation table. */
    titleKey?: string;
  }
}

export {};
