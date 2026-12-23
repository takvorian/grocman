import type { Permission } from '@/api';
import type { TextKey } from '@/shared/i18n';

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
    /** Title (breadcrumb, document title, H5) of a page that is not in the navigation table. */
    titleKey?: TextKey;
    /** The route of the navigation entry this page belongs to (`products` for one product): its path and its mark. */
    under?: string;
  }
}

export {};
