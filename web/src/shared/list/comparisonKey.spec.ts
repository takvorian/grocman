import { describe, expect, it } from 'vitest';
import { comparisonKey } from './comparisonKey';
import { containsText } from './localPage';

/** The examples of the backend's `UniqueNamesTest`: both sides fold alike. */
describe('names compared as the server compares them (W08.4, W00.6)', () => {
  it.each([
    ['case and accents', '  GÄSTE ', 'gaste'],
    ['several accents on one letter', 'e\u0323\u0302', 'e'],
    ['ß as ss', 'Straße', 'strasse'],
    ['final sigma as sigma', 'ΟΔΟΣ', '{3bf}{3b4}{3bf}{3c3}'],
    ['a typed final sigma', 'οδος', '{3bf}{3b4}{3bf}{3c3}'],
    ['compatibility forms', 'ﬁle \u017Fanft \uFF27\uFF41\uFF53\uFF54 Teil \u2163', 'file sanft gast teil iv'],
    ['every kind of white space', '\u00A0\u3000Gäste\u2009\t\n\v\f\rZimmer\u202F ', 'gaste zimmer'],
    ['other characters escaped', 'jørg \u0141ukasz z\u200Bw a\u0000b \u{1F600}', 'j{f8}rg {142}ukasz z{200b}w a{0}b {1f600}'],
    ['the braces escaped', 'j{f8}rg', 'j{7b}f8{7d}rg'],
    ['a mark on a digit kept', '1\u0301', '1{301}'],
    ['a mark on a symbol kept', '≠', '={338}'],
    ['a mark after a mark of another script', '\u0915\u093F\u0301', '{915}{93f}'],
    ['a dotted capital I', 'İstanbul', 'istanbul'],
  ])('W08.4: %s', (_rule, name, key) => {
    expect(comparisonKey(name)).toBe(key);
  });

  it('W08.4: a search finds what the server would find', () => {
    expect(containsText('Clip  jar\u00A01 l', 'JAR 1')).toBe(true);
    expect(containsText('Ντομάτες', 'ντοματεσ')).toBe(true);
    expect(containsText('Jørg', 'jorg')).toBe(false);
    expect(containsText('\u304B', '\u304C')).toBe(false); // the mark of a kana is no accent
  });
});
