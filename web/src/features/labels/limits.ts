/** The limits of the label backend (FM-QR-4 to FM-QR-6, D42 c); the server checks them all again. */

/** The longest name of a label format. */
export const NAME_MAX_LENGTH = 100;
/** The longest label text of a product. */
export const LABEL_TEXT_MAX_LENGTH = 100;
/** The most labels of one product. */
export const MAX_COPIES = 500;
/** The most products of a print list. */
export const MAX_LIST_PRODUCTS = 500;
/** Measures are stored as DECIMAL(15,4) (backend `@Amount`). */
export const MEASURE_INTEGER_DIGITS = 11;
export const MEASURE_FRACTION_DIGITS = 4;
/** The sides of a sheet, in mm. */
export const SHEET_SIDE = { min: 20, max: 600 };
export const COLUMNS = { min: 1, max: 50 };
export const ROWS = { min: 1, max: 100 };
/** FM-QR-6: the smallest code, in mm. */
export const MIN_CODE_SIZE = 12;
/** In points. */
export const FONT_SIZE = { min: 4, max: 72 };
export const TEXT_LINES = [1, 2, 3] as const;
