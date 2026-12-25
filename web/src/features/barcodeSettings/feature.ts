import { defineFeature } from '@/app/features/feature';

/** W23.3: the services of the barcode lookup, the tab "Barcode lookup" of the settings (W23.1, `SETTINGS_SECTION`). */
export default defineFeature({
  name: 'barcodeSettings',
  routes: [
    { path: 'settings/barcode', name: 'settingsBarcode', component: () => import('./BarcodeSettingsView.vue') },
  ],
});
