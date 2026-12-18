package de.tiktak.grocman.common.error;

import java.io.Serial;
import org.springframework.http.HttpStatus;

/** 409: conflict with the current state (version, uniqueness, business state). */
public class ConflictException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ConflictException(String code, Object... args) {
        super(HttpStatus.CONFLICT, code, args);
    }
}
