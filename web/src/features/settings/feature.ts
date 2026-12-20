import { defineFeature } from '@/app/features/feature';

/**
 * W23 settings: the entry `settings` of the navigation leads to the first tab the user may open; every tab is a page
 * of its own (app/navigation/sectionTabs.ts names them; the shell draws the tab bar). This feature has the tabs
 * "general" and "system"; later features add theirs under the route names of the tab table.
 */
export default defineFeature({
  name: 'settings',
  routes: [
    { path: 'settings', name: 'settings', component: () => import('./SettingsIndexView.vue') },
    { path: 'settings/general', name: 'settingsGeneral', component: () => import('./GeneralSettingsView.vue') },
    { path: 'settings/system', name: 'settingsSystem', component: () => import('./SystemSettingsView.vue') },
  ],
});
