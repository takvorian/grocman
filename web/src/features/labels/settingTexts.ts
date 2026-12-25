import { textKey } from '@/shared/i18n';
import type { SettingTexts } from '@/shared/settings';

/** FM-SET "Etiketten": the texts of the label settings (rule in `@/shared/settings/settingTexts.ts`), in page order. */
export const SETTING_TEXTS: SettingTexts = {
  'labels.defaultFormatId': {
    label: textKey('web.settings.labels.defaultFormatId.label'), help: textKey('web.settings.labels.defaultFormatId.help'),
  },
};
