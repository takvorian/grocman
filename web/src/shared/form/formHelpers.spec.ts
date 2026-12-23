import { describe, expect, it } from 'vitest';
import { copyValues, sameValues } from './equality';
import { patchBody } from './patch';
import { rulePathOf, segmentsOf, setValueAt, valueAt } from './paths';
import {
  calendarDate, decimal, maxLength, pattern, positive, required, wholeNumber, type ValidationContext,
} from './validators';
import { fromApiNumber, NOT_A_DECIMAL, toApiNumber } from '@/shared/format';
import { textKey } from '@/shared/i18n';

const EMPTY: ValidationContext = { values: {} };

describe('form helpers (W00.7)', () => {
  it('W07.2, W08.4: a factor or a capacity is more than 0; an empty one is not judged', () => {
    const rule = positive(textKey('web.form.required'));
    expect(['0', '-1', '-0.5'].map((value) => rule(value, EMPTY)?.code)).toEqual(Array(3).fill('POSITIVE'));
    expect(['', '0.0001', '5', NOT_A_DECIMAL].map((value) => rule(value, EMPTY))).toEqual(Array(4).fill(undefined));
  });

  it('W00.7: field paths as the server names them, also nested', () => {
    expect(segmentsOf('lines[2].amount')).toEqual(['lines', 2, 'amount']);
    expect(rulePathOf('lines[2].tags[0]')).toBe('lines[].tags[]');
    const values = { name: 'a', lines: [{ amount: '1' }, { amount: '2' }] };
    expect(valueAt(values, 'lines[1].amount')).toBe('2');
    expect(valueAt(values, 'name.length.x')).toBeUndefined();
    setValueAt(values, 'lines[0].amount', '5');
    expect(values.lines[0]?.amount).toBe('5');
    expect(() => setValueAt(values, '', 'x')).toThrow(RangeError);
  });

  it('W00.7: dirty means deeply different; arrays declared unordered ignore their order', () => {
    const unordered = new Set(['roles']);
    expect(sameValues({ roles: [1, 2], lines: [{ a: 1 }] }, { roles: [2, 1], lines: [{ a: 1 }] }, unordered)).toBe(true);
    expect(sameValues({ lines: [1, 2] }, { lines: [2, 1] }, unordered)).toBe(false);
    expect(sameValues({ roles: [1, 1] }, { roles: [1, 2] }, unordered)).toBe(false);
    expect(sameValues({ roles: [1] }, { roles: [1, 2] }, unordered)).toBe(false);
    expect(sameValues({ a: 1 }, { a: 1, b: 2 }, unordered)).toBe(false);
    // W00.7: null, absent and '' are the same empty text; false and 0 are values
    expect(sameValues({ note: '' }, { note: null }, unordered)).toBe(true);
    expect(sameValues({ note: '' }, {}, unordered)).toBe(true);
    expect(sameValues({ active: false }, { active: null }, unordered)).toBe(false);
    expect(sameValues({ count: 0 }, {}, unordered)).toBe(false);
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
    expect(required()('  ', EMPTY)?.code).toBe('REQUIRED');
    expect(required()([], EMPTY)?.code).toBe('REQUIRED');
    expect(required()(null, EMPTY)?.code).toBe('REQUIRED');
    expect(required()(false, EMPTY)).toBeUndefined();
    expect(maxLength(3)('abcd', EMPTY)).toEqual({ code: 'MAX_LENGTH', key: 'web.form.maxLength', args: [{ number: 3 }] });
    expect(maxLength(3)('abc', EMPTY)).toBeUndefined();
    const code = pattern(/^[a-z]+$/, textKey('web.form.invalid'));
    expect(code('ABC', EMPTY)?.code).toBe('PATTERN');
    expect(code('', EMPTY)).toBeUndefined();
    expect(code('abc', EMPTY)).toBeUndefined();
  });

  it('W00.7: decimal fields hold canonical decimals; too many digits are errors, never rounded', () => {
    const amount = decimal({ fractionDigits: 2, integerDigits: 4, min: 0, max: 5000 });
    expect(amount('1234.56', EMPTY)).toBeUndefined();
    expect(amount('', EMPTY)).toBeUndefined();
    expect(amount(NOT_A_DECIMAL, EMPTY)?.code).toBe('NOT_A_NUMBER');
    expect(amount('1,5', EMPTY)?.code).toBe('NOT_A_NUMBER');
    expect(amount('1.567', EMPTY)).toEqual({ code: 'FRACTION_DIGITS', key: 'web.form.tooManyDecimals', args: [{ number: 2 }] });
    expect(amount('12345', EMPTY)?.code).toBe('INTEGER_DIGITS');
    expect(amount('-1', EMPTY)).toEqual({ code: 'MIN', key: 'web.form.min', args: [{ number: 0 }] });
    expect(amount('5000.01', EMPTY)?.code).toBe('MAX');
    expect(decimal({ fractionDigits: 10 })('12345678.123456789', EMPTY)?.code).toBe('NOT_EXACT');
    const count = wholeNumber({ min: 1 });
    expect(count('2', EMPTY)).toBeUndefined();
    expect(count('2.5', EMPTY)?.code).toBe('NOT_WHOLE');
    expect(count('0', EMPTY)?.code).toBe('MIN');
    expect(calendarDate()('2026-02-29', EMPTY)?.code).toBe('INVALID_DATE');
    expect(calendarDate()('2024-02-29', EMPTY)).toBeUndefined();
    expect(calendarDate()('', EMPTY)).toBeUndefined();
  });

  it('W00.7: API numbers and decimal fields: no exponent, nothing rounded', () => {
    expect(fromApiNumber(1e-7)).toBe('0.0000001');
    expect(fromApiNumber(-1.25e-9)).toBe('-0.00000000125');
    expect(fromApiNumber(1e21)).toBe('1000000000000000000000');
    expect(fromApiNumber(1.5e22)).toBe('15000000000000000000000');
    expect(fromApiNumber(1e-25)).toBe('0.0000000000000000000000001');
    expect(fromApiNumber(1234.5)).toBe('1234.5');
    expect(fromApiNumber(undefined)).toBe('');
    expect(toApiNumber('1234.5')).toBe(1234.5);
    expect(toApiNumber('')).toBeNull();
    expect(() => toApiNumber('12345678.123456789')).toThrow(RangeError);
    expect(() => toApiNumber(NOT_A_DECIMAL)).toThrow(RangeError);
  });
});
