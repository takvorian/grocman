import { afterEach, describe, expect, it, vi } from 'vitest';
import { formatAmount, formatDate, formatNumber, formatRelativeDuration } from './formatters';
import type * as FormattersModule from './formatters';

const NBSP = '\u00a0';

type Formatters = typeof FormattersModule;

/**
 * Runs a check with the process (browser) time zone set to another one, on a fresh copy of the formatters, so that no
 * formatter cached in another time zone hides a dependency on the browser's zone.
 */
async function inBrowserTimeZone(timeZone: string, check: (formatters: Formatters) => void): Promise<void> {
  vi.stubEnv('TZ', timeZone);
  try {
    vi.resetModules();
    check(await import('./formatters'));
  } finally {
    vi.unstubAllEnvs();
  }
}

afterEach(() => vi.unstubAllEnvs());

describe('formatters (Q-I18N-6)', () => {
  it('runs in the time zone of the tests (Europe/Berlin)', () => {
    expect(new Date(2026, 11, 18).getTimezoneOffset()).toBe(-60);
  });

  it('numbers follow the language: de 1.250,5 – en 1,250.5', () => {
    expect(formatNumber('de', 1250.5)).toBe('1.250,5');
    expect(formatNumber('en', 1250.5)).toBe('1,250.5');
    expect(formatNumber('de', '1234567.1234')).toBe('1.234.567,1234');
    expect(formatNumber('de', 2.345678, 2)).toBe('2,35');
  });

  it('amounts carry their unit: de 1.250,5 g', () => {
    expect(formatAmount('de', 1250.5, 'g')).toBe(`1.250,5${NBSP}g`);
    expect(formatAmount('en', 0.25, 'kg')).toBe(`0.25${NBSP}kg`);
    // a conversion factor (FM-U-1) shows up to six decimals
    expect(formatAmount('de', 0.000125, 'kg', 6)).toBe(`0,000125${NBSP}kg`);
  });

  it('dates: de 18.12.2026, en 12/18/2026; API dates never move to another day', () => {
    expect(formatDate('de', '2026-12-18')).toBe('18.12.2026');
    expect(formatDate('en', '2026-12-18')).toBe('12/18/2026');
    expect(formatDate('de', '2026-03-29')).toBe('29.03.2026');
    expect(() => formatDate('de', '18.12.2026')).toThrow(RangeError);
  });

  it('L4: a date (YYYY-MM-DD) is the same day in a browser west of UTC (America/Los_Angeles) and east of it',
    async () => {
      for (const zone of ['America/Los_Angeles', 'Pacific/Kiritimati', 'Europe/Berlin']) {
        await inBrowserTimeZone(zone, (fresh) => {
          expect(fresh.formatDate('de', '2026-12-18')).toBe('18.12.2026');
          expect(fresh.formatDate('en', '2026-01-01')).toBe('01/01/2026');
        });
      }
    });

  it('L4: date-times show instants in the given (installation) time zone, not the browser one', async () => {
    await inBrowserTimeZone('America/Los_Angeles', ({ formatDateTime }) => {
      expect(formatDateTime('de', '2026-12-18T09:05:00Z', 'Europe/Berlin')).toBe('18.12.2026, 10:05');
      expect(formatDateTime('de', '2026-12-18T23:30:00Z', 'Europe/Berlin')).toBe('19.12.2026, 00:30');
      expect(formatDateTime('de', new Date('2026-07-01T09:05:00Z'), 'UTC')).toBe('01.07.2026, 09:05');
      expect(formatDateTime('en', '2026-12-18T09:05:00Z', 'UTC')).toBe('12/18/2026, 09:05 AM');
    });
  });

  it('Q-NF-5: a precise date-time has seconds and the name of the installation\'s time zone', async () => {
    await inBrowserTimeZone('America/Los_Angeles', ({ formatPreciseDateTime }) => {
      expect(formatPreciseDateTime('de', '2026-12-18T09:05:07.123456Z', 'Europe/Berlin'))
        .toBe('18.12.2026, 10:05:07 MEZ');
      expect(formatPreciseDateTime('en', new Date('2026-12-18T09:05:07Z'), 'America/New_York'))
        .toBe('12/18/2026, 04:05:07 AM EST');
    });
  });

  it('L4: "today" is the date in the installation time zone around midnight, whatever the browser says', async () => {
    const justAfterMidnightInBerlin = new Date('2026-12-18T23:30:00Z');
    await inBrowserTimeZone('America/Los_Angeles', ({ dateIn }) => {
      expect(dateIn('Europe/Berlin', justAfterMidnightInBerlin)).toBe('2026-12-19');
      expect(dateIn('America/Los_Angeles', justAfterMidnightInBerlin)).toBe('2026-12-18');
      expect(dateIn('Europe/Berlin', new Date('2026-12-18T22:59:59Z'))).toBe('2026-12-18');
    });
  });

  it('relative durations round up to whole units (W01.2 lock-out waiting time)', () => {
    expect(formatRelativeDuration('en', 300)).toBe('in 5 minutes');
    expect(formatRelativeDuration('de', 300)).toBe('in 5 Minuten');
    expect(formatRelativeDuration('de', 241)).toBe('in 5 Minuten');
    expect(formatRelativeDuration('en', 30)).toBe('in 30 seconds');
    expect(formatRelativeDuration('en', -3)).toBe('in 0 seconds');
    expect(formatRelativeDuration('en', 7200)).toBe('in 2 hours');
    expect(formatRelativeDuration('de', 90000)).toBe('in 2 Tagen');
  });
});
