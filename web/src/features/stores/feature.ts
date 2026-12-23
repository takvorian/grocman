import { defineFeature } from '@/app/features/feature';
import { PRODUCT_GROUPS_HASH } from './addresses';

/**
 * W10: stores and product groups, two lists on one page, each with its chosen record below it. The chosen record is in
 * the query (`/stores?store=3`, `?group=5`), at most one of the page. The navigation names both (W00.2): "product
 * groups" leads to their part of the page. Read with MASTERDATA_READ (navigation table), changed with MASTERDATA_WRITE.
 */
export default defineFeature({
  name: 'stores',
  routes: [
    { path: 'stores', name: 'stores', component: () => import('./StoresView.vue') },
    { path: 'product-groups', name: 'productGroups', redirect: { name: 'stores', hash: PRODUCT_GROUPS_HASH } },
  ],
});
