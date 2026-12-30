import { defineFeature } from '@/app/features/feature';

/** W02: the start page. */
export default defineFeature({
  name: 'home',
  routes: [{ path: '', name: 'home', component: () => import('./HomeView.vue') }],
});
