import { describe, expect, it } from 'vitest';
import {
  decimalToInput, fractionDigitsOf, integerDigitsOf, parseDecimalInput, plainDecimal,
} from './decimalInput';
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
});
