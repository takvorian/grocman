import { afterEach, describe, expect, it, vi } from 'vitest';
import { currencyName, knownCurrencies, knownTimeZones } from './catalogues';

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('catalogues of time zones and currencies (Q-NF-5)', () => {
  it('Q-NF-5: the browser\'s time zones plus UTC and its currencies, sorted', () => {
    const zones = knownTimeZones();
    expect(zones).toEqual(expect.arrayContaining(['UTC', 'Europe/Berlin', 'America/New_York']));
    expect(zones).toEqual(zones.toSorted());
    expect(knownCurrencies()).toEqual(expect.arrayContaining(['EUR', 'USD']));
    expect(currencyName('de', 'EUR')).toBe('Euro');
    expect(currencyName('en', 'not a code')).toBe('not a code');
  });

  it('Q-NF-5: a browser without Intl.supportedValuesOf gets no suggestions instead of an error', () => {
    vi.stubGlobal('Intl', { supportedValuesOf: undefined });
    expect(knownTimeZones()).toEqual(['UTC']);
    expect(knownCurrencies()).toEqual([]);
  });
});
