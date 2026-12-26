import { defineFeature } from '@/app/features/feature';

/**
 * W07: units and conversions. One page: the units beside (below 1,280 px: above) the chosen unit with its conversions
 * and the global conversions; the chosen unit is in the query (`/units?unit=7`), so switching units keeps the page and
 * its lists. Read with MASTERDATA_READ (navigation table), changed with MASTERDATA_WRITE.
 */
export default defineFeature({
  name: 'units',
  routes: [{ path: 'units', name: 'units', component: () => import('./UnitsView.vue') }],
});
