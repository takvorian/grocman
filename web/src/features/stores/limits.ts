/** The longest name of a store or product group (backend `NAME_MAX_LENGTH` of both). */
export const NAME_MAX_LENGTH = 100;
/** The longest description of a store or product group (backend `StoreUpdateRequest`, `ProductGroupUpdateRequest`). */
export const TEXT_MAX_LENGTH = 500;
/** FM-L-4: the longest receipt text, counted as it is stored (backend `Store.RECEIPT_TEXT_MAX_LENGTH`). */
export const RECEIPT_TEXT_MAX_LENGTH = 100;
/** The colour of a new store until the user picks one (FM-L-2: every store has a colour). */
export const NEW_STORE_COLOR = '#6B7280';
/** FM-L-2: the largest logo file the server takes (`FileService.MAX_SIZE_BYTES`), in MiB and in bytes. */
export const LOGO_MAX_MEBIBYTES = 10;
export const LOGO_MAX_BYTES = LOGO_MAX_MEBIBYTES * 1024 * 1024;
/** What the file dialog offers: the formats the server takes (D30); it recognises them from the content. */
export const LOGO_ACCEPT = '.png,.jpg,.jpeg,.gif,image/png,image/jpeg,image/gif';
/** An upload may take longer than an ordinary request, and the server lets it wait for its picture decoder. */
export const LOGO_TIMEOUT_MS = 120_000;
