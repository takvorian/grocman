package de.tiktak.grocman.barcode.domain;

import java.util.function.UnaryOperator;

/**
 * What a service literally sent.
 *
 * <p>Whole as it arrived; {@link #shown} makes what people see of it.
 *
 * @param status HTTP status
 * @param body the text
 * @param truncated whether the end of the text is missing
 */
public record RawAnswer(int status, String body, boolean truncated) {

    /** More than anybody reads, but room for a large product. */
    static final int MAX_LENGTH = 100_000;

    static RawAnswer of(int status, String body) {
        return new RawAnswer(status, body, false);
    }

    /** Without secrets, then cut off after {@value #MAX_LENGTH} characters: never through the middle of a secret. */
    RawAnswer shown(UnaryOperator<String> withoutSecrets) {
        String clean = withoutSecrets.apply(body);
        boolean tooLong = clean.length() > MAX_LENGTH;
        return new RawAnswer(status, tooLong ? clean.substring(0, MAX_LENGTH) : clean, tooLong);
    }
}
