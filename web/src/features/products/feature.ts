import type { Permission } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';
import { ProductsRoute } from './routeNames';

/**
 * W04: the products – the list (master data → products), a product with its tabs (the tab is in the query,
 * `/products/7?tab=…`), a new one and the copy of one (W04.7). Read with MASTERDATA_READ (navigation table), created
 * and copied with MASTERDATA_WRITE.
 */
const READ: readonly Permission[] = ['MASTERDATA_READ'];
const WRITE: readonly Permission[] = ['MASTERDATA_WRITE'];
const UNDER = ProductsRoute.LIST;

export default defineFeature({
  name: 'products',
  routes: [
    { path: 'products', name: ProductsRoute.LIST, component: () => import('./ProductListView.vue') },
    { path: 'products/new', name: ProductsRoute.NEW, component: () => import('./ProductNewView.vue'),
      meta: { permissions: WRITE, titleKey: textKey('web.products.new'), under: UNDER } },
    { path: 'products/:id(\\d+)', name: ProductsRoute.DETAIL, component: () => import('./ProductDetailView.vue'),
      meta: { permissions: READ, titleKey: textKey('web.products.product'), under: UNDER } },
    { path: 'products/:id(\\d+)/copy', name: ProductsRoute.COPY, component: () => import('./ProductNewView.vue'),
      meta: { permissions: WRITE, titleKey: textKey('web.products.copy.title'), under: UNDER } },
  ],
});
