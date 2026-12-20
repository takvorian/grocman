import { textKey, type TextKey } from '@/shared/i18n';

/** The texts of one setting: its label and a help text below the field. */
export interface SettingText {
  label: TextKey;
  help: TextKey;
}

/**
 * FM-SET: the texts of the settings, by setting key. Fixed rule (checked by a test against the backend's declared
 * settings): the setting `<group>.<name>` has the texts `web.settings.<group>.<name>.label` and `.help` in
 * `web-settings_*.properties`. Keys stay literals here so that the key-consistency test sees them; a setting missing
 * from this table is not shown (no raw key on the page) and fails `settingTexts.spec.ts`. The order of the table is the
 * order on the page.
 */
export const SETTING_TEXTS: Readonly<Record<string, SettingText>> = {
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
