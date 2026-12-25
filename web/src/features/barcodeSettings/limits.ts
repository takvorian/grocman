/** The limits of a barcode service (backend `BarcodeProvider`, `StoredHeader`). */
export const NAME_MAX_LENGTH = 100;
export const CONTACT_MAX_LENGTH = 200;
export const ADDRESS_MAX_LENGTH = 1000;
/** The longest key or header value. */
export const SECRET_MAX_LENGTH = 4096;
export const HEADER_NAME_MAX_LENGTH = 100;
export const PATH_MAX_LENGTH = 300;
export const MOST_HEADERS = 10;
/** FM-BC-3: the time limit of a service, in seconds. */
export const MIN_TIMEOUT_SECONDS = 1;
export const MAX_TIMEOUT_SECONDS = 10;
export const DEFAULT_TIMEOUT_SECONDS = 3;
/** Shorter keys and header values are not hidden in the raw answer of a test (backend `SecretMask`). */
export const SHORTEST_HIDDEN = 4;
