package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import java.io.Serial;
import org.springframework.http.HttpStatus;

/**
 * 401 {@code INVALID_CREDENTIALS}: unknown user, wrong password, inactive user or user without password - deliberately
 * indistinguishable (W01.2).
 */
public class InvalidCredentialsException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    public InvalidCredentialsException() {
        super(HttpStatus.UNAUTHORIZED, ErrorCodes.INVALID_CREDENTIALS);
    }
}
