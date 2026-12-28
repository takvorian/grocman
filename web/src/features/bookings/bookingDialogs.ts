import { defineBookingDialogs } from '@/shared/booking';

/** W19, W20, W03.7: the dialogs the stock page opens; the pages of the same forms are in `feature.ts`. */
export default defineBookingDialogs({
  purchase: () => import('./PurchaseDialog.vue'),
  consumption: () => import('./ConsumptionDialog.vue'),
  opening: () => import('./OpeningDialog.vue'),
  transfer: () => import('./TransferDialog.vue'),
  split: () => import('./SplitDialog.vue'),
  merge: () => import('./MergeDialog.vue'),
  stateChange: () => import('./StateChangeDialog.vue'),
  amount: () => import('./CorrectionDialog.vue'),
  dueDate: () => import('./CorrectionDialog.vue'),
  chillFrom: () => import('./CorrectionDialog.vue'),
  container: () => import('./ContainerDialog.vue'),
  note: () => import('./NoteDialog.vue'),
  spoilage: () => import('./SpoilageDialog.vue'),
});
