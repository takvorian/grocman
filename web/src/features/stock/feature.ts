import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';

/**
 * W03: the stock. Entry, icon and permission (STOCK_READ) come from the navigation table; the settings tab "Stock & shelf
 * life" (W23.1) from the shell's tab table.
 */
export default defineFeature({
  name: 'stock',
  routes: [
    { path: 'stock', name: 'stock', component: () => import('./StockView.vue') },
    // W06.6: the entries in one table
    { path: 'stock/entries', name: 'stockEntryTable', component: () => import('./entryTable/EntryTableView.vue'),
      meta: { under: 'stock', permissions: ['STOCK_BOOK'], titleKey: textKey('web.stockEntries.title') } },
    { path: 'settings/stock', name: 'settingsStock', component: () => import('./StockSettingsView.vue') },
  ],
});
