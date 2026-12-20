import { createRouter, createWebHistory, type Router, type RouterHistory } from 'vue-router';
import type { Feature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { guardUnsavedChanges } from '@/shared/form/unsavedChanges';
import { guardNavigation, type SessionState, type StartupState } from './guard';
import { buildRoutes } from './routes';
import './meta';

export interface RouterOptions {
  session: SessionState;
  startup: StartupState;
  features?: readonly Feature[];
  history?: RouterHistory;
}

/**
 * The router of the application: shell routes plus the routes of every feature, guarded by guardNavigation and then
 * by the question about unsaved changes (W00.7).
 */
export function createAppRouter(options: RouterOptions): Router {
  const router = createRouter({
    history: options.history ?? createWebHistory(),
    routes: buildRoutes(options.features ?? FEATURES),
  });
  router.beforeEach((to) => guardNavigation(to, options.session, options.startup));
  guardUnsavedChanges(router);
  return router;
}
