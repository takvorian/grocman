import { defineBookingDialogs } from '@/shared/booking';

/** W19: the dialogs the stock page opens; the pages of the same forms are in `feature.ts`. */
export default defineBookingDialogs({
  purchase: () => import('./PurchaseDialog.vue'),
  consumption: () => import('./ConsumptionDialog.vue'),
  spoilage: () => import('./SpoilageDialog.vue'),
});
