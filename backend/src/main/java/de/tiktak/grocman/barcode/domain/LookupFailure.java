package de.tiktak.grocman.barcode.domain;

/**
 * Why a barcode service gave no usable answer (FM-BC-3); label {@code common.enum.LookupFailure.<VALUE>}. A failure
 * leads to the next service and is never kept in the cache (D34).
 */
public enum LookupFailure {

    /** No complete answer within the time limit of the service. */
    TIMEOUT,
    /** Unknown host, refused connection, broken transfer, invalid certificate. */
    UNREACHABLE,
    /** The service limits requests (HTTP 429, 503), or GrocMan holds back to stay below its limit. */
    RATE_LIMITED,
    /** HTTP 401 or 403: the key is missing, wrong or expired. */
    ACCESS_DENIED,
    /** Any other HTTP status than found or not found. */
    HTTP_ERROR,
    /** The service points to another address; redirects are never followed. */
    REDIRECTED,
    /** The answer is larger than GrocMan reads. */
    TOO_LARGE,
    /** The answer is no JSON of the expected form. */
    NOT_READABLE,
    /** The address leads to this machine or, for addresses from a third party, into the own network. */
    ADDRESS_REFUSED,
    /** The address needs a key and none is stored, or it cannot be decrypted any more. */
    KEY_MISSING
}
