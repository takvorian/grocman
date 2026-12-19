import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { parseProperties } from '../src/test/properties.ts';

/** Keys the web app needs before any server text is available (shared/i18n/builtInTexts.ts). */
export const BUILT_IN_KEY = /^(web\.login\.system\.|common\.app\.name$)/;
/** Built-in languages: English (the fallback) and German, which every key has (Q-I18N-8). */
export const BUILT_IN_LANGUAGES = ['en', 'de'] as const;
const TEXT_FILES = ['web-app', 'common'];

/** Reads the built-in texts from the backend's shipped property files (`<file>_<language>.properties`). */
export function readBuiltInTexts(textDirectory: string): Record<string, Record<string, string>> {
  return Object.fromEntries(BUILT_IN_LANGUAGES.map((language) => {
    const texts: Record<string, string> = {};
    for (const file of TEXT_FILES) {
      const content = readFileSync(join(textDirectory, `${file}_${language}.properties`), 'utf8');
      for (const [key, text] of parseProperties(content)) {
        if (BUILT_IN_KEY.test(key)) {
          texts[key] = text;
        }
      }
    }
    return [language, texts];
  }));
}
