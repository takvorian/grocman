package de.tiktak.grocman.security.api;

import java.time.Instant;

/**
 * A pairing code just created (API-AUTH {@code POST /auth/pairing}, A01.1).
 *
 * @param code the one-time code, shown only in this answer; part of the QR code
 * @param expiresAt end of validity
 */
public record PairingCodeResponse(String code, Instant expiresAt) {

    /** Never prints the code (logs, exception messages). */
    @Override
    public String toString() {
        return "PairingCodeResponse[code=***, expiresAt=" + expiresAt + "]";
    }
}
