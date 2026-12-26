import { defineFeature } from '@/app/features/feature';

/**
 * W08: locations and container types, two lists on one page, each with its chosen record beside it (below 1,280 px:
 * below it). The chosen record is in the query (`/locations?location=3`, `?containerType=5`), at most one of the page.
 * Read with MASTERDATA_READ (navigation table), changed with MASTERDATA_WRITE.
 */
export default defineFeature({
  name: 'locations',
  routes: [{ path: 'locations', name: 'locations', component: () => import('./LocationsView.vue') }],
});
