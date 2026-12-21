import { defineFeature } from '@/app/features/feature';

/**
 * W22: keys and key types. One page: the key types beside (below 1,280 px: above) the keys of the chosen type; the
 * chosen type is in the query (`/keys?type=7`), so switching types keeps the page and its list. Readable by every
 * signed-in user (D3), changed with KEYS_WRITE.
 */
export default defineFeature({
  name: 'keys',
  routes: [{ path: 'keys', name: 'keys', component: () => import('./KeysView.vue') }],
});
