import { readdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { parseProperties } from './properties';

/** The backend's shipped default texts (Q-I18N-2, D1): one file pair per module. */
/** Tests run in web/ (npm scripts). */
export const TEXT_DIRECTORY = resolve(process.cwd(), '../backend/src/main/resources/i18n');
const FILE_NAME = /^([a-z0-9-]+)_([A-Za-z0-9-]+)\.properties$/;

export type ShippedLanguage = 'en' | 'de';

const cache = new Map<ShippedLanguage, Map<string, string>>();

/** All shipped texts of a language, every scope. */
export function shippedTexts(language: ShippedLanguage): Map<string, string> {
  const cached = cache.get(language);
  if (cached !== undefined) {
    return cached;
  }
  const texts = new Map<string, string>();
  for (const file of readdirSync(TEXT_DIRECTORY)) {
    const name = FILE_NAME.exec(file);
    if (name?.[2] === language) {
      for (const [key, text] of parseProperties(readFileSync(join(TEXT_DIRECTORY, file), 'utf8'))) {
        texts.set(key, text);
      }
    }
  }
  cache.set(language, texts);
  return texts;
}

/** What GET /i18n/{locale}?scope=web delivers: web.* and common.*, without sign-in only web.login.* and common.app.*. */
export function deliveredTexts(language: ShippedLanguage, signedIn: boolean): Record<string, string> {
  const delivered: Record<string, string> = {};
  for (const [key, text] of shippedTexts(language)) {
    const inScope = key.startsWith('web.') || key.startsWith('common.');
    const anonymous = key.startsWith('web.login.') || key.startsWith('common.app.');
    if (inScope && (signedIn || anonymous)) {
      delivered[key] = text;
    }
  }
  return delivered;
}
