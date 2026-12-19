import { defineFeature } from '@/app/features/feature';

/** W02 (start page): in M0 only a welcome; the tiles follow with their features. */
export default defineFeature({
  name: 'home',
  routes: [{ path: '', name: 'home', component: () => import('./HomeView.vue') }],
});
