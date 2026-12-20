import type { TextKey } from '@/shared/i18n';

/** The texts of one setting: its label and a help text below the field. */
export interface SettingText {
  label: TextKey;
  help: TextKey;
}

/**
 * FM-SET: the texts of the settings of one page, by setting key; the order of the table is the order on the page.
 * Fixed rule: the setting `<group>.<name>` has the texts `web.settings.<group>.<name>.label` and `.help` in
 * `web-settings_*.properties` (the backend's `SettingTextsTest` checks every setting it declares). A feature that shows
 * settings exports its table as `SETTING_TEXTS` from `src/features/<feature>/settingTexts.ts`, with literal keys
 * (`textKey('web.settings.stock.expiryLeadDays.label')`) so that the key-consistency test sees them;
 * `settingTexts.spec.ts` checks every such table against the rule and the text files. A setting missing from the
 * table of its page is not shown (never a raw key).
 */
export type SettingTexts = Readonly<Record<string, SettingText>>;
