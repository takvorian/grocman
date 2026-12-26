import type { Validator } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import type { CodeCheck } from '@/shared/scan';
import { CODE_MAX_LENGTH, codeOf, isCode } from '@/shared/scan/codeText';

const GTIN = /^\d{12,14}$/;
const GTIN_LENGTH = 14;

/** Codes on the labels this application and Grocy print; they name a record, not a package. */
const OWN_LABEL = /^(grocman|grcy):/i;

/** The code as the server stores it: without white space. */
export const barcodeOf = codeOf;

/** Two codes with the same key are the same barcode (backend `BarcodeCodes.key`): case is ignored, a GTIN has 14 digits. */
export function barcodeKey(text: string): string {
  const code = barcodeOf(text);
  return GTIN.test(code) ? code.padStart(GTIN_LENGTH, '0') : code.toUpperCase();
}

export const isSameBarcode = (left: string, right: string): boolean => barcodeKey(left) === barcodeKey(right);

/** FM-P-4, D40 (a): whether a code (`barcodeOf`) can be a barcode: only such a one may stand in the path of a request. */
export function isBarcode(code: string): boolean {
  return isCode(code) && !OWN_LABEL.test(code);
}

/** The same at the field; an empty one is the business of `required`. */
export const validBarcode: Validator = (value) => {
  const code = barcodeOf(String(value));
  if (OWN_LABEL.test(code)) {
    return { code: 'BARCODE_IS_LABEL', key: textKey('web.products.barcodes.isLabel') };
  }
  return code === '' || isBarcode(code) ? undefined
    : { code: 'BARCODE_INVALID', key: textKey('web.products.barcodes.invalid'), args: [{ number: CODE_MAX_LENGTH }] };
};

/** The same for the camera: what is no barcode is said there, and the camera goes on. */
export const barcodeCheck: CodeCheck = (code) => validBarcode(code, { values: {} });
