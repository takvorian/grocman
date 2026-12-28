import { defineBookingDialogs } from '@/shared/booking';

/** W19.2, W19.3: the dialogs the stock page opens; the pages of the same forms are in `feature.ts`. */
export default defineBookingDialogs({
  consumption: () => import('./ConsumptionDialog.vue'),
  spoilage: () => import('./SpoilageDialog.vue'),
});
