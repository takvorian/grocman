import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';

/** Test support only (W05.6): a page that needs a product, as booking a purchase or a recipe will. */
export const callerFeature = defineFeature({
  name: 'caller',
  routes: [{ path: 'caller', name: 'caller', component: () => import('./CallerView.vue'),
    meta: { titleKey: textKey('web.products.title') } }],
});
