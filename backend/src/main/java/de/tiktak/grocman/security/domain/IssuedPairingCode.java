package de.tiktak.grocman.security.domain;

import java.time.Instant;

/**
 * A pairing code just created (A01.1): the only moment its text exists.
 *
 * @param code the code in clear text; shown once, never stored or logged
 * @param expiresAt end of validity
 */
public record IssuedPairingCode(String code, Instant expiresAt) {

    /** Never prints the code (logs, exception messages). */
    @Override
    public String toString() {
        return "IssuedPairingCode[code=***, expiresAt=" + expiresAt + "]";
    }
}
