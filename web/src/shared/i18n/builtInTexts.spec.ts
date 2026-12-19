import { describe, expect, it } from 'vitest';
import { shippedTexts } from '@/test/shippedTexts';
import { BUILT_IN_TEXTS, builtInLanguage } from './builtInTexts';

const BUILT_IN_KEY = /^(web\.login\.system\.|common\.app\.name$)/;

describe('built-in texts (F1, Q-I18N-3)', () => {
  it.each(['en', 'de'] as const)('the bundle carries exactly the built-in texts of the backend files (%s)',
    (language) => {
      const expected = Object.fromEntries([...shippedTexts(language)].filter(([key]) => BUILT_IN_KEY.test(key)));
      expect(BUILT_IN_TEXTS[language]).toEqual(expected);
      expect(Object.keys(expected)).toContain('web.login.system.unreachable');
    });

  it('the language is the first wish with built-in texts, by its base language', () => {
    expect(builtInLanguage(['fr', 'de-AT', 'en'], 'en')).toBe('de');
    expect(builtInLanguage([null, undefined, 'EN-us'], 'de')).toBe('en');
    expect(builtInLanguage(['fr'], 'en')).toBe('en');
  });
});
