package de.tiktak.grocman.common.error;

import java.io.Serial;
import org.springframework.http.HttpStatus;

/** 422: the request is valid but a business rule forbids executing it. */
public class BusinessRuleException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    public BusinessRuleException(String code, Object... args) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, code, args);
    }
}
