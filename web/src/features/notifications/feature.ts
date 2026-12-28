import { defineFeature } from '@/app/features/feature';

/** W23.2: the settings tab "Notifications"; tab, title and permission come from the shell's tab table. */
export default defineFeature({
  name: 'notifications',
  routes: [{ path: 'settings/notifications', name: 'settingsNotifications',
    component: () => import('./NotificationSettingsView.vue') }],
});
