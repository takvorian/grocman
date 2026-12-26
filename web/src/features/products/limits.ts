/** The longest name of a product (backend `ProductUpdateRequest`). */
export const NAME_MAX_LENGTH = 100;
/** The longest description of a product (backend `ProductUpdateRequest`). */
export const DESCRIPTION_MAX_LENGTH = 2000;
/** The longest short text of a label (backend `Product.LABEL_TEXT_MAX_LENGTH`). */
export const LABEL_TEXT_MAX_LENGTH = 100;
/** An amount as the server stores it: DECIMAL(15,4). */
export const AMOUNT = { fractionDigits: 4, integerDigits: 11 } as const;
/** D36 (h): the longest shelf life in days (backend `ShelfLife.MAX_DAYS`). */
export const MAX_DAYS = 36_500;
/** FM-P-9: the largest picture file the server takes (`FileService.MAX_SIZE_BYTES`), in MiB and in bytes. */
export const PICTURE_MAX_MEBIBYTES = 10;
export const PICTURE_MAX_BYTES = PICTURE_MAX_MEBIBYTES * 1024 * 1024;
/** What the file dialog offers: the formats the server takes (D30); it recognises them from the content. */
export const PICTURE_ACCEPT = '.png,.jpg,.jpeg,.gif,image/png,image/jpeg,image/gif';
/** An upload may take longer than an ordinary request, and the server lets it wait for its picture decoder. */
export const PICTURE_TIMEOUT_MS = 120_000;
/** A price as the server stores it: DECIMAL(12,4) (backend `@Price`). */
export const PRICE = { fractionDigits: 4, integerDigits: 8 } as const;
/** The longest note of a barcode (backend `ProductBarcode.NOTE_MAX_LENGTH`). */
export const BARCODE_NOTE_MAX_LENGTH = 500;
/** The longest note of a price (backend `ProductPrice.NOTE_MAX_LENGTH`). */
export const PRICE_NOTE_MAX_LENGTH = 500;
