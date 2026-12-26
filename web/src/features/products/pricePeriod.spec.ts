import { describe, expect, it } from 'vitest';
import { defaultPeriod, monthsBefore, periodQuery, rangeProblems } from './pricePeriod';

const TODAY = '2026-08-31';
const OPEN = { from: '', to: '' };
const setting = (value: string | undefined, defaultValue?: string) => [{ key: 'shopping.priceHistoryPeriod', type: 'ENUM' as const,
  secret: false, stored: value !== undefined, changeable: false, value, defaultValue }] as Parameters<typeof defaultPeriod>[0];

describe('the period of a price history (W04.9, FM-PR-6)', () => {
  it.each([['2026-08-31', 6, '2026-02-28'], ['2024-08-31', 6, '2024-02-29'], ['2026-03-15', 12, '2025-03-15'],
    ['2026-01-31', 1, '2025-12-31']])('FM-PR-6: %s less %d months is %s, as the backend counts', (date, months, expected) => {
    expect(monthsBefore(date, months)).toBe(expected);
  });

  it('FM-PR-6: the setting decides the first choice, else its default, else what is shipped', () => {
    expect(defaultPeriod(setting('ALL'))).toBe('ALL');
    expect(defaultPeriod(setting(undefined, 'SIX_MONTHS'))).toBe('SIX_MONTHS');
    expect(defaultPeriod(setting('NEW_VALUE'))).toBe('ONE_YEAR');
    expect(defaultPeriod([])).toBe('ONE_YEAR');
  });

  it('FM-PR-6: the server is always told a limit, or it would take the one of its setting', () => {
    expect(periodQuery('SIX_MONTHS', OPEN, TODAY)).toEqual({ from: '2026-02-28', to: undefined });
    expect(periodQuery('ALL', { from: '2026-01-01', to: '2026-02-01' }, TODAY)).toEqual({ from: '1900-01-01', to: undefined });
    expect(periodQuery('CUSTOM', OPEN, TODAY)).toEqual({ from: '1900-01-01', to: undefined });
    expect(periodQuery('CUSTOM', { from: '', to: '2026-02-01' }, TODAY)).toEqual({ from: undefined, to: '2026-02-01' });
  });

  it('W04.9: a day that is none and a reversed period are named at their field', () => {
    expect(rangeProblems({ from: '2026-02-30', to: '' }).from).toHaveLength(1);
    expect(rangeProblems({ from: '2026-03-02', to: '2026-03-01' })).toMatchObject({ from: [], to: [{ code: 'PERIOD_REVERSED' }] });
    expect(rangeProblems({ from: '2026-03-01', to: '2026-03-01' })).toEqual({ from: [], to: [] });
  });
});
