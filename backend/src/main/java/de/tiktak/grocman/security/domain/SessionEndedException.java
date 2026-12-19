package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import java.io.Serial;
import org.springframework.http.HttpStatus;

/**
 * 401 {@code UNAUTHENTICATED}: the web session of the request was ended while the request ran (an administrator set
 * or removed the password or deactivated the user), so it may no longer create anything (A01.1).
 */
public class SessionEndedException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    public SessionEndedException() {
        super(HttpStatus.UNAUTHORIZED, ErrorCodes.UNAUTHENTICATED);
    }
}
