import { describe, expect, it } from 'vitest';
import { formatAmount, formatDate, formatDateTime, formatNumber, formatRelativeDuration } from './formatters';

const NBSP = '\u00a0';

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
  });

  it('dates: de 18.12.2026, en 12/18/2026; API dates never move to another day', () => {
    expect(formatDate('de', '2026-12-18')).toBe('18.12.2026');
    expect(formatDate('en', '2026-12-18')).toBe('12/18/2026');
    expect(formatDate('de', '2026-03-29')).toBe('29.03.2026');
    expect(formatDate('de', new Date(2026, 11, 18, 23, 30))).toBe('18.12.2026');
    expect(() => formatDate('de', '18.12.2026')).toThrow(RangeError);
  });

  it('date-times show instants in the browser time zone or the given one', () => {
    expect(formatDateTime('de', '2026-12-18T09:05:00Z')).toBe('18.12.2026, 10:05');
    expect(formatDateTime('de', new Date('2026-07-01T09:05:00Z'), 'UTC')).toBe('01.07.2026, 09:05');
    expect(formatDateTime('en', '2026-12-18T09:05:00Z', 'UTC')).toBe('12/18/2026, 09:05 AM');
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
