import { textKey } from '@/shared/i18n';
import type { SettingTexts } from '@/shared/settings';

/** FM-SET "Allgemein": the texts of the general settings (rule in `@/shared/settings/settingTexts.ts`), in page order. */
export const SETTING_TEXTS: SettingTexts = {
  'general.timeZone': {
    label: textKey('web.settings.general.timeZone.label'), help: textKey('web.settings.general.timeZone.help'),
  },
  'general.currency': {
    label: textKey('web.settings.general.currency.label'), help: textKey('web.settings.general.currency.help'),
  },
  'general.weekStart': {
    label: textKey('web.settings.general.weekStart.label'), help: textKey('web.settings.general.weekStart.help'),
  },
  'general.colorScheme': {
    label: textKey('web.settings.general.colorScheme.label'), help: textKey('web.settings.general.colorScheme.help'),
  },
};
