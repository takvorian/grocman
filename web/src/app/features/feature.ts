import type { RouteRecordRaw } from 'vue-router';

/**
 * A feature of the web app (CLAUDE.md, web conventions): `src/features/<name>/feature.ts` exports one as default. Its
 * routes become pages inside the shell; a route whose name appears in the navigation table (app/navigation) gets its
 * navigation entry, breadcrumb and permission check from there.
 */
export interface Feature {
  /** Unique name, the folder name. */
  name: string;
  /** Child routes of the shell; paths without leading slash. */
  routes: RouteRecordRaw[];
}

export function defineFeature(feature: Feature): Feature {
  return feature;
}
