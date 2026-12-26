import type { Validator } from '@/shared/form';
import { textKey } from '@/shared/i18n';

/** FM-P-4, D40 (a): the longest barcode (backend `BarcodeCodes.MAX_LENGTH`). */
const MAX_LENGTH = 64;
/** What the server removes from a code: every space, tab and line break. */
const WHITE_SPACE = /[\p{Zs}\t\n\v\f\r]+/gu;
/** Printable ASCII with a letter or digit, without the characters that do not arrive safely in the path of an address. */
const BARCODE = /^(?=.*[0-9A-Za-z])(?!.*[/\\;%])[!-~]+$/;

const GTIN = /^\d{12,14}$/;
const GTIN_LENGTH = 14;

/** Codes on the labels this application and Grocy print; they name a record, not a package. */
const OWN_LABEL = /^(grocman|grcy):/i;

/** The code as the server stores it: without white space. */
export function barcodeOf(text: string): string {
  return text.replaceAll(WHITE_SPACE, '');
}

/** Two codes with the same key are the same barcode (backend `BarcodeCodes.key`): case is ignored, a GTIN has 14 digits. */
export function barcodeKey(text: string): string {
  const code = barcodeOf(text);
  return GTIN.test(code) ? code.padStart(GTIN_LENGTH, '0') : code.toUpperCase();
}

export const isSameBarcode = (left: string, right: string): boolean => barcodeKey(left) === barcodeKey(right);

/** Whether a code (`barcodeOf`) can be a barcode: only such a one may stand in the path of a request. */
export function isBarcode(code: string): boolean {
  return code.length <= MAX_LENGTH && BARCODE.test(code) && !OWN_LABEL.test(code);
}

/** The same at the field; an empty one is the business of `required`. */
export const validBarcode: Validator = (value) => {
  const code = barcodeOf(String(value));
  if (OWN_LABEL.test(code)) {
    return { code: 'BARCODE_IS_LABEL', key: textKey('web.products.barcodes.isLabel') };
  }
  return code === '' || isBarcode(code) ? undefined
    : { code: 'BARCODE_INVALID', key: textKey('web.products.barcodes.invalid'), args: [{ number: MAX_LENGTH }] };
};
