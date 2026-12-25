import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { LabelsRoute } from './routeNames';

/**
 * W27: printing QR labels (entry `labels` of the navigation), the label formats as its sub-page and as the settings tab
 * "Labels" (W23.1), there with the default format.
 */
export default defineFeature({
  name: 'labels',
  routes: [
    { path: 'labels', name: LabelsRoute.PRINT, component: () => import('./LabelsView.vue') },
    { path: 'labels/formats', name: LabelsRoute.FORMATS, component: () => import('./LabelFormatsView.vue'),
      meta: { under: LabelsRoute.PRINT, titleKey: textKey('web.labels.formats.title') } },
    { path: 'settings/labels', name: LabelsRoute.SETTINGS, component: () => import('./LabelSettingsView.vue') },
  ],
});
