import { defineFeature } from '@/app/features/feature';

/**
 * W03: the stock. Entry, icon and permission (STOCK_READ) come from the navigation table; the settings tab "Stock & shelf
 * life" (W23.1) from the shell's tab table.
 */
export default defineFeature({
  name: 'stock',
  routes: [
    { path: 'stock', name: 'stock', component: () => import('./StockView.vue') },
    { path: 'settings/stock', name: 'settingsStock', component: () => import('./StockSettingsView.vue') },
  ],
});
