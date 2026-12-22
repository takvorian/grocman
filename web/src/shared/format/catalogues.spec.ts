import { describe, expect, it } from 'vitest';
import { currencyName } from './catalogues';

describe('names of currencies (Q-NF-5)', () => {
  it('Q-NF-5: a currency is named in the language; a code the browser does not know stays as it is', () => {
    expect(currencyName('de', 'EUR')).toBe('Euro');
    expect(currencyName('en', 'USD')).toBe('US Dollar');
    expect(currencyName('en', 'not a code')).toBe('not a code');
  });
});
