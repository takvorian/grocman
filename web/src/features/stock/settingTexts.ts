import { textKey } from '@/shared/i18n';
import type { SettingTexts } from '@/shared/settings';

/** FM-SET "Bestand & Haltbarkeit": the texts of the stock settings (rule in `@/shared/settings/settingTexts.ts`), in page order. */
export const SETTING_TEXTS: SettingTexts = {
  'stock.defaultUnitId': {
    label: textKey('web.settings.stock.defaultUnitId.label'), help: textKey('web.settings.stock.defaultUnitId.help'),
  },
  'stock.defaultLocationId': {
    label: textKey('web.settings.stock.defaultLocationId.label'), help: textKey('web.settings.stock.defaultLocationId.help'),
  },
  'stock.bestBeforeLeadDays': {
    label: textKey('web.settings.stock.bestBeforeLeadDays.label'), help: textKey('web.settings.stock.bestBeforeLeadDays.help'),
  },
  'stock.useByLeadDays': {
    label: textKey('web.settings.stock.useByLeadDays.label'), help: textKey('web.settings.stock.useByLeadDays.help'),
  },
  'stock.chillLeadDays': {
    label: textKey('web.settings.stock.chillLeadDays.label'), help: textKey('web.settings.stock.chillLeadDays.help'),
  },
};
