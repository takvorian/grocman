import type { Permission } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { textKey } from '@/shared/i18n';

/** Every call of /i18n/texts and the language maintenance needs it (contract `x-required-permission`). */
const SETTINGS_ADMIN: readonly Permission[] = ['SETTINGS_ADMIN'];

/**
 * W25 languages and texts, the tab "Languages & texts" of the settings (W23.1). The settings frame (route `settings`)
 * draws the tab bar above every route whose name starts with `settingsTexts`; these pages draw their own header and
 * the sub-navigation between texts and languages.
 */
export default defineFeature({
  name: 'texts',
  routes: [
    { path: 'settings/texts', name: 'settingsTexts', component: () => import('./TextsView.vue'),
      meta: { permissions: SETTINGS_ADMIN, titleKey: textKey('web.texts.title') } },
    { path: 'settings/texts/languages', name: 'settingsTextsLanguages', component: () => import('./LanguagesView.vue'),
      meta: { permissions: SETTINGS_ADMIN, titleKey: textKey('web.languages.title') } },
  ],
});
