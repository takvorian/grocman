// @vitest-environment node
import { describe, expect, it } from 'vitest';
import { shippedTexts } from '@/test/shippedTexts';
import type { SettingTexts } from './settingTexts';

/**
 * The text tables of the settings pages: every feature that shows settings exports `SETTING_TEXTS` from its
 * `settingTexts.ts`. The backend's `SettingTextsTest` checks that every setting it declares has its texts in the text
 * files; this test checks that the tables and the text files agree, so a setting cannot vanish from its page.
 */
const TABLES = import.meta.glob<{ SETTING_TEXTS: SettingTexts }>('../../features/*/settingTexts.ts', { eager: true });
/** The texts of a setting `<group>.<name>`: `web.settings.<group>.<name>.label` / `.help`. */
const SETTING_TEXT_KEY = /^web\.settings\.([a-z][A-Za-z0-9]*\.[a-z][A-Za-z0-9]*)\.(label|help)$/;

function tables(): SettingTexts[] {
  return Object.values(TABLES).map((module) => module.SETTING_TEXTS);
}

function shippedSettingKeys(language: 'en' | 'de'): Set<string> {
  return new Set([...shippedTexts(language).keys()].flatMap((key) => SETTING_TEXT_KEY.exec(key)?.[1] ?? []));
}

describe('texts of the settings (FM-SET, Q-I18N-8)', () => {
  it('FM-SET: the tables follow the rule web.settings.<group>.<name>.label / .help; no setting is in two tables', () => {
    expect(tables().length).toBeGreaterThan(0);
    const keys = tables().flatMap((table) => Object.keys(table));
    expect(keys).toEqual(expect.arrayContaining(['general.timeZone', 'general.currency']));
    expect(new Set(keys).size).toBe(keys.length);
    for (const table of tables()) {
      for (const [key, texts] of Object.entries(table)) {
        expect(texts).toEqual({ label: `web.settings.${key}.label`, help: `web.settings.${key}.help` });
      }
    }
  });

  it('FM-SET: the tables and the text files name the same settings, with label and help in both languages', () => {
    const inTables = new Set(tables().flatMap((table) => Object.keys(table)));
    for (const language of ['en', 'de'] as const) {
      const shipped = shippedTexts(language);
      expect(shippedSettingKeys(language)).toEqual(inTables);
      const missing = [...inTables].flatMap((key) => [`web.settings.${key}.label`, `web.settings.${key}.help`])
        .filter((key) => !shipped.has(key));
      expect(missing).toEqual([]);
    }
  });
});
