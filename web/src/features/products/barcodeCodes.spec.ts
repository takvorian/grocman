import { describe, expect, it } from 'vitest';
import { barcodeOf, isBarcode, isSameBarcode, validBarcode } from './barcodeCodes';

describe('the codes of packages (FM-P-4, D40 (a))', () => {
  it('FM-P-4: white space is no part of a code, wherever it stands', () => {
    expect(barcodeOf(' 400 1234\t567893\r\n')).toBe('4001234567893');
    expect(barcodeOf('400\u00a01234')).toBe('4001234');
  });

  it.each(['4001234567893', 'MILK-2', 'a', 'https:x?y=1&z#1', '1'.repeat(64)])('FM-P-4: %s can be a barcode', (code) => {
    expect(isBarcode(code)).toBe(true);
    expect(validBarcode(code, { values: {} })).toBeUndefined();
  });

  it.each(['a/b', 'a\\b', 'a;b', '50%', '..', '---', 'Käse', '1'.repeat(65)])(
    'D40 (a), Q-SEC-7: %s cannot, so it never gets into the path of a request', (code) => {
      expect(isBarcode(code)).toBe(false);
      expect(validBarcode(code, { values: {} })).toMatchObject({ code: 'BARCODE_INVALID', args: [{ number: 64 }] });
    });

  it.each(['grocman:p:1', 'GRCY:p:1:x'])('FM-P-4, D40: %s is the code of a printed label, no barcode', (code) => {
    expect(isBarcode(code)).toBe(false);
    expect(validBarcode(code, { values: {} })).toMatchObject({ code: 'BARCODE_IS_LABEL' });
  });

  it.each([
    ['milk-2', 'MILK-2', true], ['012345678905', '0012345678905', true], ['0012345678905', '00012345678905', true],
    ['01234567', '1234567', false], ['4001234567893', '4001234567894', false], [' 400 123', '400123', true],
  ])('FM-P-4: %s and %s: the same barcode? %s', (left, right, same) => {
    expect(isSameBarcode(left, right)).toBe(same);
  });

  it('an empty field is not an invalid code', () => {
    expect(isBarcode('')).toBe(false);
    expect(validBarcode(' ', { values: {} })).toBeUndefined();
  });
});
