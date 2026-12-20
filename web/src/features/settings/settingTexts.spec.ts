// @vitest-environment node
import { readdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { shippedTexts } from '@/test/shippedTexts';
import { SETTING_TEXTS } from './settingTexts';

/** The backend's Java sources: the declarations of the settings (SettingDefinition.global / .secret). */
const BACKEND_SOURCES = resolve(process.cwd(), '../backend/src/main/java');
const GLOBAL_SETTING = /SettingDefinition\s*\.\s*(?:global|secret)\(\s*"([^"]+)"/g;
/** Comments (examples in Javadoc) are no declarations. */
const COMMENT = /\/\*[\s\S]*?\*\/|\/\/.*$/gm;

function declaredGlobalSettings(): string[] {
  return readdirSync(BACKEND_SOURCES, { recursive: true }).map(String).filter((file) => file.endsWith('.java'))
    .flatMap((file) => [...readFileSync(join(BACKEND_SOURCES, file), 'utf8').replace(COMMENT, '')
      .matchAll(GLOBAL_SETTING)]
      .map((match) => match[1] as string));
}

describe('texts of the settings (FM-SET, Q-I18N-8)', () => {
  it('FM-SET: every global setting the backend declares has its texts in the table', () => {
    const declared = declaredGlobalSettings();
    expect(declared).toEqual(expect.arrayContaining(['general.timeZone', 'general.currency']));
    expect(declared.filter((key) => SETTING_TEXTS[key] === undefined)).toEqual([]);
  });

  it('FM-SET: the texts follow the rule web.settings.<group>.<name>.label / .help and exist in both languages', () => {
    for (const [key, texts] of Object.entries(SETTING_TEXTS)) {
      expect(texts).toEqual({ label: `web.settings.${key}.label`, help: `web.settings.${key}.help` });
    }
    for (const language of ['en', 'de'] as const) {
      const shipped = shippedTexts(language);
      const missing = Object.values(SETTING_TEXTS).flatMap((texts) => [texts.label, texts.help])
        .filter((key) => !shipped.has(key));
      expect(missing).toEqual([]);
    }
  });
});
