import type { Permission } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { ImportRoute } from './routeNames';

const SETTINGS_ADMIN: readonly Permission[] = ['SETTINGS_ADMIN'];

/**
 * W26: the tab "Import" of the settings, a guided flow on one page, and the logs of all runs below the tab "System"
 * (FM-IMP-5), whose page leads there.
 */
export default defineFeature({
  name: 'imports',
  routes: [
    { path: 'settings/import', name: ImportRoute.IMPORT, component: () => import('./ImportView.vue') },
    { path: 'settings/system/imports', name: ImportRoute.RUNS, component: () => import('./ImportRunListView.vue'),
      meta: { permissions: SETTINGS_ADMIN, titleKey: textKey('web.import.runs.title') } },
    { path: 'settings/system/imports/:id', name: ImportRoute.RUN, component: () => import('./ImportRunView.vue'),
      meta: { permissions: SETTINGS_ADMIN, titleKey: textKey('web.import.run.page') } },
  ],
});
