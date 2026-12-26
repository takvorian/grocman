/** The longest code (backend `BarcodeCodes.MAX_LENGTH`). */
export const CODE_MAX_LENGTH = 64;
/** What the server removes from a code: every space, tab and line break. */
const WHITE_SPACE = /[\p{Zs}\t\n\v\f\r]+/gu;
/** Printable ASCII with a letter or digit, without the characters that do not arrive safely in the path of an address. */
const CODE = /^(?=.*[0-9A-Za-z])(?!.*[/\\;%])[!-~]+$/;

/** A scanned or typed code as the server reads it: without white space. */
export function codeOf(text: string): string {
  return text.replaceAll(WHITE_SPACE, '');
}

/** FM-P-4, FM-QR-2: whether a code (`codeOf`) can be a barcode or the code of a label. */
export function isCode(code: string): boolean {
  return code.length <= CODE_MAX_LENGTH && CODE.test(code);
}
