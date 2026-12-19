// @vitest-environment node
import { readdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { parseProperties } from '@/test/properties';
import { shippedTexts, TEXT_DIRECTORY } from '@/test/shippedTexts';
import { allDynamicKeys } from './dynamicKeys';

/**
 * Q-I18N-8: every text key the web app uses exists in English and German in the backend's shipped texts.
 * Keys are found as string literals in the source (`'web.…'`, `'common.…'` with at least three segments): text keys are
 * never assembled from parts (ESLint rejects template literals in t()), except the enum keys of shared/i18n/dynamicKeys,
 * which are checked through their declaration.
 */
const SOURCE = resolve(process.cwd(), 'src');
const KEY_LITERAL = /['"`]((?:web|common)(?:\.[A-Za-z0-9_]+){2,})['"`]/g;
const EXCLUDED = [/\.spec\.ts$/, /^test\//, /^api\/generated\//];
/** Shown before sign-in (W01): the server delivers only these keys to anonymous callers (Q-SEC-1). */
const PUBLIC_FILES = ['app/auth/LoginView.vue', 'app/shell/LanguageSwitcher.vue', 'shared/ui/AppLogo.vue'];
const ANONYMOUS_KEY = /^(web\.login\.|common\.app\.)/;
const WEB_APP_FILE = 'web-app_en.properties';

function sourceFiles(): string[] {
  return readdirSync(SOURCE, { recursive: true }).map(String)
    .map((file) => file.replaceAll('\\', '/'))
    .filter((file) => /\.(ts|vue)$/.test(file) && !EXCLUDED.some((pattern) => pattern.test(file)));
}

function keysIn(file: string): string[] {
  return [...readFileSync(join(SOURCE, file), 'utf8').matchAll(KEY_LITERAL)].map((match) => match[1] ?? '');
}

const usedKeys = new Map<string, string>(sourceFiles().flatMap((file) => keysIn(file).map((key) => [key, file])));

describe('text keys of the web app (Q-I18N-8)', () => {
  it('finds the keys of the source', () => {
    expect(keysIn('app/auth/LoginView.vue')).toContain('web.login.submit');
    expect(usedKeys.has('web.nav.settings')).toBe(true);
  });

  it.each(['en', 'de'] as const)('every key used in the source exists in %s', (language) => {
    const texts = shippedTexts(language);
    const missing = [...usedKeys].filter(([key]) => !texts.has(key)).map(([key, file]) => `${key} (${file})`);
    expect(missing).toEqual([]);
  });

  it.each(['en', 'de'] as const)('every declared dynamic key exists in %s', (language) => {
    const texts = shippedTexts(language);
    expect(allDynamicKeys().filter((key) => !texts.has(key))).toEqual([]);
  });

  it('pages before sign-in use only texts the server delivers without sign-in', () => {
    const notDelivered = PUBLIC_FILES.flatMap((file) => keysIn(file).filter((key) => !ANONYMOUS_KEY.test(key)));
    expect(notDelivered).toEqual([]);
  });

  it('every text of web-app_*.properties is used (no stale texts)', () => {
    const shipped = parseProperties(readFileSync(join(TEXT_DIRECTORY, WEB_APP_FILE), 'utf8'));
    expect([...shipped.keys()].filter((key) => !usedKeys.has(key))).toEqual([]);
  });
});
