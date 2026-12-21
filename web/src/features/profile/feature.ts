import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';

/** W23.5: the own profile, opened from the user menu ("Profile"); every signed-in user may open it. */
export default defineFeature({
  name: 'profile',
  routes: [{ path: 'profile', name: 'profile', component: () => import('./ProfileView.vue'),
    meta: { titleKey: textKey('web.profile.title') } }],
});
