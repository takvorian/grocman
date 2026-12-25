// @vitest-environment node
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { parseProperties } from '@/test/properties';
import { shippedTexts, TEXT_DIRECTORY } from '@/test/shippedTexts';
import { codeOf, publicRoutes, sourceFiles, staticClosure, stringLiterals } from '@/test/sources';
import { allDynamicKeys } from './dynamicKeys';

/**
 * Q-I18N-8: every text key the web app uses exists in English and German in the backend's shipped texts.
 * Keys are the string literals of the code (`'web.…'`, `'common.…'` with at least three segments; comments do not
 * count): `t()` takes only literals or keys stored with textKey('…') (ESLint, types), except the enum keys of
 * shared/i18n/dynamicKeys, which are checked through their declaration.
 */
const KEY = /^(?:web|common)(?:\.[A-Za-z0-9_]+){2,}$/;
const ANONYMOUS_KEY = /^(web\.login\.|common\.app\.)/;
/** Text files of the web app (`web-<area>_en.properties`): every text in them must be used. */
const WEB_TEXT_FILE = /^web-[A-Za-z0-9-]+_en\.properties$/;

function keysInCode(code: string): string[] {
  return stringLiterals(code).filter((literal) => KEY.test(literal));
}

function keysIn(file: string): string[] {
  return codeOf(file).flatMap(keysInCode);
}

const usedKeys = new Map<string, string>(sourceFiles().flatMap((file) => keysIn(file).map((key) => [key, file])));

describe('text keys of the web app (Q-I18N-8)', () => {
  it('finds the keys of scripts and templates, but not of comments', () => {
    expect(keysIn('app/auth/LoginView.vue')).toContain('web.login.submit');
    expect(usedKeys.has('web.nav.settings')).toBe(true);
    expect(keysInCode(`// t('web.only.comment')\n/* 'web.block.comment' */ const k = 'web.real.key';`))
      .toEqual(['web.real.key']);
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

  it('H10: pages before sign-in (public routes and all they import) use only texts delivered without sign-in', () => {
    const routes = publicRoutes();
    expect(routes.map((route) => route.component)).toEqual(['app/auth/LoginView.vue']);
    const files = staticClosure(routes.map((route) => route.component));
    expect(files).toEqual(expect.arrayContaining(['app/shell/LanguageSwitcher.vue', 'shared/ui/UiTextField.vue']));
    const notDelivered = [
      ...routes.flatMap((route) => keysInCode(route.code).map((key) => `${key} (route table)`)),
      ...files.flatMap((file) => keysIn(file).map((key) => `${key} (${file})`)),
    ].filter((entry) => !ANONYMOUS_KEY.test(entry));
    expect(notDelivered).toEqual([]);
  });

  it('every text of the web text files (web-*_en.properties) is used (no stale texts)', () => {
    const files = readdirSync(TEXT_DIRECTORY).filter((file) => WEB_TEXT_FILE.test(file));
    expect(files).toContain('web-app_en.properties');
    const unused = files.flatMap((file) => [...parseProperties(readFileSync(join(TEXT_DIRECTORY, file), 'utf8')).keys()]
      .filter((key) => !usedKeys.has(key)).map((key) => `${key} (${file})`));
    expect(unused).toEqual([]);
  });
});
