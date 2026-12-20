import { describe, expect, it } from 'vitest';
import {
  decimalToInput, fractionDigitsOf, integerDigitsOf, parseDecimalInput, plainDecimal,
} from './decimalInput';
import { isCalendarDate, isDateRange } from './calendarDate';
import { compareText, decimalSeparator, formatPrice, groupSeparator, isoDateTimeIn } from './formatters';

describe('decimal input in the user\'s language (W00.7, Q-I18N-6)', () => {
  it('W00.7: German reads 1.234,5 and 1234,5; English 1,234.5 and 1234.5; nothing ambiguous is guessed', () => {
    expect(parseDecimalInput('de', '1.234,50')).toBe('1234.5');
    expect(parseDecimalInput('de', ' 1234,5 ')).toBe('1234.5');
    expect(parseDecimalInput('de', '-0,25')).toBe('-0.25');
    expect(parseDecimalInput('de', ',5')).toBe('0.5');
    expect(parseDecimalInput('de', '007')).toBe('7');
    expect(parseDecimalInput('en', '1,234.5')).toBe('1234.5');
    expect(parseDecimalInput('en', '+12')).toBe('12');
    expect(parseDecimalInput('de', '1.5')).toBeUndefined();
    expect(parseDecimalInput('en', '1,5')).toBeUndefined();
    expect(parseDecimalInput('en', '1.2.3')).toBeUndefined();
    expect(parseDecimalInput('en', 'abc')).toBeUndefined();
    expect(parseDecimalInput('en', '-')).toBeUndefined();
    expect(parseDecimalInput('en', '')).toBeNull();
    expect(parseDecimalInput('de', '1 23,4')).toBeUndefined();
    expect(parseDecimalInput('en', '1 234.5')).toBeUndefined();
    expect(parseDecimalInput('de', ' 1.234,5 ')).toBe('1234.5');
    expect(parseDecimalInput('en', '-0.00')).toBe('0');
    expect(parseDecimalInput('en', '١٢')).toBeUndefined();
  });

  it('W00.7: digits are counted on the canonical form', () => {
    expect(fractionDigitsOf('1.25')).toBe(2);
    expect(fractionDigitsOf('12')).toBe(0);
    expect(integerDigitsOf('-1234.5')).toBe(4);
  });

  it('W00.7: values of the API are edited in the language with every digit', () => {
    expect(decimalToInput('de', 1234.5)).toBe('1234,5');
    expect(decimalToInput('en', '0.0001')).toBe('0.0001');
    expect(decimalToInput('de', null)).toBe('');
    expect(decimalToInput('de', undefined)).toBe('');
    expect(plainDecimal(1e-7)).toBe('0.0000001');
    expect(plainDecimal(12)).toBe('12');
  });

  it('Q-NF-5: prices in the installation currency with up to four decimals', () => {
    expect(formatPrice('de', 1.5, 'EUR')).toBe('1,50\u00a0€');
    expect(formatPrice('de', 0.1234, 'EUR')).toBe('0,1234\u00a0€');
    expect(formatPrice('en', 1.5, 'USD')).toBe('$1.50');
    expect(formatPrice('en', '3', 'JPY')).toBe('¥3');
  });

  it('Q-I18N-6: separators, collation and ISO date-times', () => {
    expect([decimalSeparator('de'), groupSeparator('de')]).toEqual([',', '.']);
    expect([decimalSeparator('en'), groupSeparator('en')]).toEqual(['.', ',']);
    expect(compareText('de', 'Äpfel', 'Birnen')).toBeLessThan(0);
    expect(compareText('en', 'item 2', 'item 10')).toBeLessThan(0);
    expect(isoDateTimeIn('Europe/Berlin', new Date('2026-12-18T23:30:00Z'))).toBe('2026-12-19 00:30');
  });

  it('W00.6: calendar dates are real dates between 1900-01-01 and 9999-12-31; a range has from ≤ to', () => {
    expect(['2026-02-28', '2024-02-29', '1900-01-01', '9999-12-31'].every(isCalendarDate)).toBe(true);
    expect(['2026-02-29', '2026-02-30', '2026-04-31', '2026-13-01', '2026-00-10', '0000-99-99', '1899-12-31',
      '2026-1-01', ' 2026-01-01', '', null, 20260101].some(isCalendarDate)).toBe(false);
    expect(isDateRange('2026-01-01', '2026-01-01')).toBe(true);
    expect(isDateRange('', '2026-01-01')).toBe(true);
    expect(isDateRange('2026-01-02', '2026-01-01')).toBe(false);
    expect(isDateRange('2026-02-30', '')).toBe(false);
    expect(isDateRange(undefined, '')).toBe(false);
  });
});
