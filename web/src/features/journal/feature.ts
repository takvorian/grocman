import { defineFeature } from '@/app/features/feature';

/** W21: the journal of the stock. Entry, icon and permission (JOURNAL_READ) come from the navigation table. */
export default defineFeature({
  name: 'journal',
  routes: [{ path: 'journal', name: 'journal', component: () => import('./JournalView.vue') }],
});
