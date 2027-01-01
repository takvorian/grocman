import { textKey } from '@/shared/i18n';
import type { SettingTexts } from '@/shared/settings';

/** FM-SET group `import` (W26.2): the texts of the connection to Grocy (rule in `@/shared/settings/settingTexts.ts`). */
export const SETTING_TEXTS: SettingTexts = {
  'import.grocyAddress': {
    label: textKey('web.settings.import.grocyAddress.label'), help: textKey('web.settings.import.grocyAddress.help'),
  },
  'import.grocyApiKey': {
    label: textKey('web.settings.import.grocyApiKey.label'), help: textKey('web.settings.import.grocyApiKey.help'),
  },
};
