import { textKey } from '@/shared/i18n';
import type { SettingTexts } from '@/shared/settings';

/** FM-SET "Einkauf": the texts of the shopping settings (rule in `@/shared/settings/settingTexts.ts`), in page order. */
export const SETTING_TEXTS: SettingTexts = {
  'shopping.priceHistoryPeriod': {
    label: textKey('web.settings.shopping.priceHistoryPeriod.label'),
    help: textKey('web.settings.shopping.priceHistoryPeriod.help'),
  },
};
