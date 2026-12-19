package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import java.io.Serial;
import org.springframework.http.HttpStatus;

/**
 * 401 {@code PAIRING_CODE_INVALID}: the pairing code is malformed, unknown, already used or expired, or its user is
 * inactive - deliberately indistinguishable (A01.1).
 */
public class PairingCodeInvalidException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    public PairingCodeInvalidException() {
        super(HttpStatus.UNAUTHORIZED, ErrorCodes.PAIRING_CODE_INVALID);
    }
}
