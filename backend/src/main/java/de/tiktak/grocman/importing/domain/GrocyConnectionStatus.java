package de.tiktak.grocman.importing.domain;

/** Result of the connection check (W26.2). It says no more than the answer proves. */
public enum GrocyConnectionStatus {

    OK,
    /** No address is stored. */
    NO_ADDRESS,
    /** No key is stored, or it cannot be decrypted any more. */
    NO_KEY,
    /** The stored key has characters no request can carry. */
    KEY_UNUSABLE,
    /** The address leads to this machine itself or is blocked for another reason ({@code AddressRules}). */
    ADDRESS_REFUSED,
    /** No connection. */
    UNREACHABLE,
    /** No complete answer in time. */
    TIMEOUT,
    /** The address points to another one; redirects are never followed. */
    REDIRECTED,
    /** 401 or 403: by Grocy or by a proxy with a sign-in of its own. */
    ACCESS_REFUSED,
    /** Something answers, but no API of Grocy; also a wrong path. */
    NOT_GROCY,
    /** Any other HTTP status. */
    HTTP_ERROR,
    /** The answer is larger than GrocMan reads. */
    TOO_LARGE,
    /** Older than {@link GrocyVersion#OLDEST}, or no version GrocMan can read. */
    VERSION_NOT_SUPPORTED
}
