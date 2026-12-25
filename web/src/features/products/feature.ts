import type { Permission } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { ProductsRoute } from './routeNames';

/**
 * W04: the products – the list (master data → products), a product with its tabs (the tab is in the query,
 * `/products/7?tab=…`), a new one and the copy of one (W04.7), and the table that edits many (W06). All need MASTERDATA_READ, the
 * permission of the navigation entry they are `under`; creating, copying and the table need MASTERDATA_WRITE as well.
 */
const WRITE: readonly Permission[] = ['MASTERDATA_WRITE'];
const UNDER = ProductsRoute.LIST;

export default defineFeature({
  name: 'products',
  routes: [
    { path: 'products', name: ProductsRoute.LIST, component: () => import('./ProductListView.vue') },
    { path: 'products/new', name: ProductsRoute.NEW, component: () => import('./ProductNewView.vue'),
      meta: { permissions: WRITE, titleKey: textKey('web.products.new'), under: UNDER } },
    { path: 'products/bulk', name: ProductsRoute.BULK, component: () => import('./ProductBulkView.vue'),
      meta: { permissions: WRITE, titleKey: textKey('web.products.bulk.title'), under: UNDER } },
    { path: 'products/:id(\\d+)', name: ProductsRoute.DETAIL, component: () => import('./ProductDetailView.vue'),
      meta: { titleKey: textKey('web.products.product'), under: UNDER } },
    { path: 'products/:id(\\d+)/copy', name: ProductsRoute.COPY, component: () => import('./ProductCopyView.vue'),
      meta: { permissions: WRITE, titleKey: textKey('web.products.copy.title'), under: UNDER } },
  ],
});
