package de.tiktak.grocman.settings.domain;

import java.io.Serial;
import java.util.List;

/**
 * A value does not fit its setting; carries the field code ({@code common.error.ErrorCodes.FIELD_…}) and its arguments.
 * Never carries the value itself: it may be a secret.
 */
class InvalidSettingValueException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String code;
    private final transient List<Object> args;

    InvalidSettingValueException(String code, Object... args) {
        super(code, null, false, false);
        this.code = code;
        this.args = List.of(args);
    }

    String code() {
        return code;
    }

    List<Object> args() {
        return args;
    }
}
