package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A field error whose text lives in the test file {@code i18n/i18ntest_*.properties}, so a test can edit it without
 * touching texts of the application. Added with {@code @Import}.
 */
@TestComponent
@RestController
public class I18nTestController {

    static final String PATH = "/api/v1/i18n-test/field-error";
    static final String FIELD_CODE = "I18NTEST_FIELD";
    static final String FIELD_TEXT_KEY = "server.validation." + FIELD_CODE;

    @PostMapping(PATH)
    @AuthenticatedEndpoint
    public void fieldError() {
        throw new ValidationException(new FieldViolation("field", FIELD_CODE));
    }
}
