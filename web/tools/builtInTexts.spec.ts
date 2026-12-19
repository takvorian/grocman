// @vitest-environment node
import { fileURLToPath, URL } from 'node:url';
import { describe, expect, it } from 'vitest';
import { readBuiltInTexts } from './builtInTexts.ts';

const TEXT_DIRECTORY = fileURLToPath(new URL('../../backend/src/main/resources/i18n', import.meta.url));

describe('built-in texts read at build time (F1)', () => {
  it('are the web.login.system.* texts and the application name, in English and German with the same keys', () => {
    const texts = readBuiltInTexts(TEXT_DIRECTORY);
    expect(Object.keys(texts)).toEqual(['en', 'de']);
    expect(Object.keys(texts.de ?? {}).sort()).toEqual(Object.keys(texts.en ?? {}).sort());
    expect(texts.en).toMatchObject({
      'common.app.name': 'GrocMan',
      'web.login.system.unreachable': 'The server cannot be reached.',
      'web.login.system.retry': 'Try again',
    });
    expect(texts.de?.['web.login.system.retry']).toBe('Erneut versuchen');
    expect(Object.keys(texts.en ?? {}).every((key) => /^(web\.login\.system\.|common\.app\.name$)/.test(key)))
      .toBe(true);
  });
});
