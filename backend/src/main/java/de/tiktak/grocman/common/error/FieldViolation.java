package de.tiktak.grocman.common.error;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One invalid field of a request: rendered as {@code errors[{ field, code, message }]}, the message is the text
 * {@code server.validation.<code>} with {@code args} as placeholders {@code {0}}, {@code {1}} ….
 */
public record FieldViolation(String field, String code, List<Object> args) {

    public FieldViolation {
        args = Collections.unmodifiableList(new ArrayList<>(args));
    }

    public FieldViolation(String field, String code, Object... args) {
        this(field, code, Arrays.asList(args));
    }
}
