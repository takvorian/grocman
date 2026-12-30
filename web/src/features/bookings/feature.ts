import { defineFeature } from '@/app/features/feature';

/** W19, W20, W00.2: the bookings as pages of their own; the same forms are the dialogs of `bookingDialogs.ts`. */
export default defineFeature({
  name: 'bookings',
  routes: [
    { path: 'bookings/purchase', name: 'bookingPurchase', component: () => import('./PurchaseView.vue') },
    { path: 'bookings/consumption', name: 'bookingConsume', component: () => import('./ConsumptionView.vue') },
    { path: 'bookings/opening', name: 'bookingOpen', component: () => import('./OpeningView.vue') },
    { path: 'bookings/transfer', name: 'bookingTransfer', component: () => import('./TransferView.vue') },
    { path: 'bookings/split', name: 'bookingSplit', component: () => import('./SplitView.vue') },
    { path: 'bookings/merge', name: 'bookingMerge', component: () => import('./MergeView.vue') },
    { path: 'bookings/state-change', name: 'bookingStateChange', component: () => import('./StateChangeView.vue') },
    { path: 'bookings/spoilage', name: 'bookingSpoil', component: () => import('./SpoilageView.vue') },
  ],
});
