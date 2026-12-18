package de.tiktak.grocman.common.error;

import java.io.Serial;
import org.springframework.http.HttpStatus;

/** 404: the requested resource does not exist. */
public class NotFoundException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    public NotFoundException(String code, Object... args) {
        super(HttpStatus.NOT_FOUND, code, args);
    }
}
