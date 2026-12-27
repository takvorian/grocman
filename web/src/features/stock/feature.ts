import { defineFeature } from '@/app/features/feature';

/** W03: the stock. Entry, icon and permission (STOCK_READ) come from the navigation table. */
export default defineFeature({
  name: 'stock',
  routes: [{ path: 'stock', name: 'stock', component: () => import('./StockView.vue') }],
});
