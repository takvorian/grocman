import { describe, expect, it } from 'vitest';
import { copyValues, sameValues } from './equality';
import { patchBody } from './patch';
import { expandRulePath, rulePathOf, segmentsOf, setValueAt, valueAt } from './paths';
import { decimal, maxLength, pattern, required, wholeNumber, type ValidationContext } from './validators';
import { textKey } from '@/shared/i18n';

const EN: ValidationContext = { locale: 'en', values: {} };
const DE: ValidationContext = { locale: 'de', values: {} };

describe('form helpers (W00.7)', () => {
  it('W00.7: field paths as the server names them, also nested', () => {
    expect(segmentsOf('lines[2].amount')).toEqual(['lines', 2, 'amount']);
    expect(rulePathOf('lines[2].tags[0]')).toBe('lines[].tags[]');
    const values = { name: 'a', lines: [{ amount: '1' }, { amount: '2' }] };
    expect(valueAt(values, 'lines[1].amount')).toBe('2');
    expect(valueAt(values, 'name.length.x')).toBeUndefined();
    setValueAt(values, 'lines[0].amount', '5');
    expect(values.lines[0]?.amount).toBe('5');
    expect(() => setValueAt(values, '', 'x')).toThrow(RangeError);
    expect(expandRulePath(values, 'lines[].amount')).toEqual(['lines[0].amount', 'lines[1].amount']);
    expect(expandRulePath(values, 'name')).toEqual(['name']);
    expect(expandRulePath(values, 'missing[].x')).toEqual([]);
  });

  it('W00.7: dirty means deeply different; arrays declared unordered ignore their order', () => {
    const unordered = new Set(['roles']);
    expect(sameValues({ roles: [1, 2], lines: [{ a: 1 }] }, { roles: [2, 1], lines: [{ a: 1 }] }, unordered)).toBe(true);
    expect(sameValues({ lines: [1, 2] }, { lines: [2, 1] }, unordered)).toBe(false);
    expect(sameValues({ roles: [1, 1] }, { roles: [1, 2] }, unordered)).toBe(false);
    expect(sameValues({ roles: [1] }, { roles: [1, 2] }, unordered)).toBe(false);
    expect(sameValues({ a: 1 }, { a: 1, b: 2 }, unordered)).toBe(false);
    const original = { nested: { list: [{ x: 1 }] } };
    const copy = copyValues(original);
    expect(copy).toEqual(original);
    expect(copy.nested.list[0]).not.toBe(original.nested.list[0]);
  });

  it('W00.7: PATCH bodies: changed fields only, cleared texts of clearable fields as null', () => {
    expect(patchBody({ email: ' ', name: '' }, ['email'])).toEqual({ email: null, name: '' });
    expect(patchBody({})).toEqual({});
  });

  it('W00.7: required, max length and pattern', () => {
    expect(required()('  ', EN)?.code).toBe('REQUIRED');
    expect(required()([], EN)?.code).toBe('REQUIRED');
    expect(required()(null, EN)?.code).toBe('REQUIRED');
    expect(required()(false, EN)).toBeUndefined();
    expect(maxLength(3)('abcd', DE)).toEqual({ code: 'MAX_LENGTH', key: 'web.form.maxLength', args: ['3'] });
    expect(maxLength(3)('abc', DE)).toBeUndefined();
    const code = pattern(/^[a-z]+$/, textKey('web.form.invalid'));
    expect(code('ABC', EN)?.code).toBe('PATTERN');
    expect(code('', EN)).toBeUndefined();
    expect(code('abc', EN)).toBeUndefined();
  });

  it('W00.7: decimals in the language of the user; too many digits are errors, never rounded', () => {
    const amount = decimal({ fractionDigits: 2, integerDigits: 4, min: 0, max: 5000 });
    expect(amount('1.234,56', DE)).toBeUndefined();
    expect(amount('1,234.56', EN)).toBeUndefined();
    expect(amount('', EN)).toBeUndefined();
    expect(amount(3, EN)).toBeUndefined();
    expect(amount('1.5', DE)?.code).toBe('NOT_A_NUMBER');
    expect(amount('1,567', DE)).toEqual({ code: 'FRACTION_DIGITS', key: 'web.form.tooManyDecimals', args: ['2'] });
    expect(amount('12345', EN)?.code).toBe('INTEGER_DIGITS');
    expect(amount('-1', EN)).toEqual({ code: 'MIN', key: 'web.form.min', args: ['0'] });
    expect(amount('5000.01', EN)?.code).toBe('MAX');
    const count = wholeNumber({ min: 1 });
    expect(count('2', EN)).toBeUndefined();
    expect(count('2.5', EN)?.code).toBe('NOT_WHOLE');
    expect(count('0', EN)?.code).toBe('MIN');
  });
});
