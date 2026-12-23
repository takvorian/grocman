import { defineFeature } from '@/app/features/feature';

/**
 * W09: the states of stock entries and the actions that lead to them, two lists on one page, each with its chosen record
 * beside it (`/states?state=3`, `?action=5`, at most one of the page). The state changes per product (W09.2, W09.3) join
 * the page with their package. Read with MASTERDATA_READ (navigation table), changed with MASTERDATA_WRITE.
 */
export default defineFeature({
  name: 'states',
  routes: [{ path: 'states', name: 'actionsStates', component: () => import('./StatesView.vue') }],
});
